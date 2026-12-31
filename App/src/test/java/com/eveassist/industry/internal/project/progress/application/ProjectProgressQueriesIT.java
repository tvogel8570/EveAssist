package com.eveassist.industry.internal.project.progress.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.AddProjectProductCommand;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.inventory.StockSource;
import com.eveassist.sde.TypeId;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** A project's progress from what its containers hold. The stored assets are written straight into their tables. */
class ProjectProgressQueriesIT extends IntegrationTest {

    private static final long STATION = 60003760L;
    private static final int CONTAINER_TYPE = 3293;
    /** The test SDE's hauler, which has a blueprint, and Tritanium. */
    private static final int HAULER = 1001;
    private static final int TRITANIUM = 34;
    private static final int BLUEPRINT = 2001;

    @Autowired
    ProjectProgressQueries queries;

    @Autowired
    ProjectContainers containers;

    @Autowired
    ProjectEditing editing;

    @Autowired
    ProjectEntry entry;

    @Autowired
    ProjectRepository projects;

    @Autowired
    JdbcClient jdbc;

    private static long itemId() {
        return 1_000_000_000_000L + ThreadLocalRandom.current().nextLong(1_000_000_000L);
    }

    private Viewer builder() {
        var viewer = viewerFor(newSub());
        for (var feature : new Feature[] {Feature.INVENTORY, Feature.CORPORATION_ASSETS}) {
            jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (:owner, :feature)")
                    .param("owner", viewer.accountId().value()).param("feature", feature.name()).update();
        }
        return viewer;
    }

    private UUID corporation(Viewer viewer) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO corporation (public_id, owner_account_id, eve_corporation_id, name, named_at)
                VALUES (:id, :owner, 98000001, 'Test Industries', now())
                """).param("id", id).param("owner", viewer.accountId().value()).update();
        return id;
    }

    /** An item in a container, or loose in the hangar when {@code container} is null. */
    private long asset(UUID corporation, Long container, int type, long quantity, boolean assembled, String name) {
        var item = itemId();
        jdbc.sql("""
                INSERT INTO corporation_asset (corporation_id, item_id, type_id, quantity, location_id, location_type,
                    location_flag, is_singleton, root_location_id, depth, held, name, container_type_id)
                VALUES (:corporation, :item, :type, :quantity, :location, 'item', 'Unlocked', :assembled, :station,
                    :depth, :held, :name, :boxType)
                """)
                .param("corporation", corporation).param("item", item).param("type", type).param("quantity", quantity)
                .param("location", container == null ? STATION : container).param("station", STATION)
                .param("assembled", assembled).param("depth", container == null ? 0 : 1)
                .param("held", container == null ? "HANGAR" : "IN_CONTAINER").param("name", name)
                .param("boxType", container == null ? null : CONTAINER_TYPE).update();
        return item;
    }

    private ProjectId haulers(Viewer viewer, String name, long quantity) {
        var id = projects.create(viewer, name, null);
        var version = projects.find(viewer, id).orElseThrow().version();
        editing.addProduct(viewer, new AddProjectProductCommand(id, new TypeId(HAULER), quantity, version));
        return id;
    }

    private static ProgressRow row(java.util.List<ProgressRow> rows, int type) {
        return rows.stream().filter(row -> row.line().type().value() == type).findFirst().orElseThrow();
    }

    @Test
    void whatIsInTheProjectsContainersComesOffWhatIsLeft() {
        var viewer = builder();
        var corporation = corporation(viewer);
        var box = asset(corporation, null, CONTAINER_TYPE, 1, true, "Haulers");
        var project = haulers(viewer, "Haulers", 3);
        var nothing = queries.of(viewer, project);
        var neededTritanium = row(nothing.bought(), TRITANIUM).line().needed();
        assertThat(neededTritanium).isPositive();
        assertThat(nothing.containers()).isEmpty();

        containers.link(viewer, project, box, null);
        asset(corporation, box, HAULER, 1, false, null);
        asset(corporation, box, HAULER, 1, true, "Assembled, so not stock");
        asset(corporation, box, TRITANIUM, 5, false, null);
        asset(corporation, box, BLUEPRINT, 1, true, null);      // a blueprint copy is marked assembled

        var view = queries.of(viewer, project);

        assertThat(row(view.built(), HAULER).line()).satisfies(line -> {
            assertThat(line.needed()).isEqualTo(3);
            assertThat(line.have()).isEqualTo(1);
            assertThat(line.missing()).isEqualTo(2);
        });
        assertThat(row(view.bought(), TRITANIUM).line().have()).isEqualTo(5);
        assertThat(row(view.bought(), TRITANIUM).line().needed()).isLessThan(neededTritanium);
        assertThat(view.containers()).hasSize(1);
    }

    @Test
    void theGatherListSaysWhereElseAMissingItemIsAndWhichOfItAnotherProjectHolds() {
        var viewer = builder();
        var corporation = corporation(viewer);
        var mine = asset(corporation, null, CONTAINER_TYPE, 1, true, "Mine");
        var theirs = asset(corporation, null, CONTAINER_TYPE, 1, true, "Theirs");
        asset(corporation, null, TRITANIUM, 7, false, null);
        asset(corporation, theirs, TRITANIUM, 9, false, null);
        asset(corporation, mine, TRITANIUM, 1, false, null);
        var project = haulers(viewer, "Haulers", 3);
        containers.link(viewer, project, mine, null);
        containers.link(viewer, haulers(viewer, "Other haulers", 1), theirs, null);

        var elsewhere = row(queries.of(viewer, project).bought(), TRITANIUM).elsewhere();

        assertThat(elsewhere).extracting(place -> place.holding().quantity(), GatherPlace::usedBy).containsExactly(
                org.assertj.core.groups.Tuple.tuple(7L, null), org.assertj.core.groups.Tuple.tuple(9L, "Other haulers"));
    }

    @Test
    void anArchivedProjectCountsNoStockAndEveryStateCanBeAsked() {
        var viewer = builder();
        var corporation = corporation(viewer);
        var box = asset(corporation, null, CONTAINER_TYPE, 1, true, "Box");
        asset(corporation, box, HAULER, 2, false, null);
        var project = haulers(viewer, "Haulers", 3);
        containers.link(viewer, project, box, null);

        editing.archive(viewer, project);

        var view = queries.of(viewer, project);
        assertThat(view.archived()).isTrue();
        assertThat(row(view.built(), HAULER).line().have()).isZero();
    }

    @Test
    void anotherAccountCannotAskForAProjectsProgressOrARead() {
        var owner = builder();
        var project = haulers(owner, "Mine", 1);
        var other = builder();

        assertThatThrownBy(() -> queries.of(other, project)).isInstanceOf(ProjectNotFoundException.class);
        assertThatThrownBy(() -> entry.refreshProgress(other, project, false))
                .isInstanceOf(ProjectNotFoundException.class);
    }

    @Test
    void aCorporationWithNoDirectorIsSaidWithTheRows() {
        var viewer = builder();
        corporation(viewer);

        var view = queries.of(viewer, haulers(viewer, "Haulers", 1));

        assertThat(view.assetsOn()).isTrue();
        assertThat(view.sources()).extracting(StockSource::state).containsExactly(StockSource.State.NO_DIRECTOR);
    }
}
