package com.eveassist.industry.internal.project.progress.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Linking the corporation's containers to projects. The stored assets are written straight into their tables. */
class ProjectContainersIT extends IntegrationTest {

    private static final long STATION = 60003760L;
    private static final int CONTAINER_TYPE = 3293;
    private static final int SHIP_TYPE = 1001;

    @Autowired
    ProjectContainers containers;

    @Autowired
    ProjectEditing editing;

    @Autowired
    ProjectRepository projects;

    @Autowired
    JdbcClient jdbc;

    private static long itemId() {
        return 1_000_000_000_000L + ThreadLocalRandom.current().nextLong(1_000_000_000L);
    }

    /** A viewer with the Corporation assets feature on. */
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

    private long asset(UUID corporation, int type, boolean assembled, String name) {
        var item = itemId();
        jdbc.sql("""
                INSERT INTO corporation_asset (corporation_id, item_id, type_id, quantity, location_id, location_type,
                    location_flag, is_singleton, root_location_id, depth, held, name)
                VALUES (:corporation, :item, :type, 1, :station, 'station', 'CorpSAG1', :assembled, :station, 0,
                    'HANGAR', :name)
                """)
                .param("corporation", corporation).param("item", item).param("type", type).param("station", STATION)
                .param("assembled", assembled).param("name", name).update();
        return item;
    }

    private FacilityId facility(Viewer viewer) {
        var id = UUID.randomUUID();
        jdbc.sql("INSERT INTO facility (public_id, owner_account_id, name) VALUES (:id, :owner, 'Home')")
                .param("id", id).param("owner", viewer.accountId().value()).update();
        return new FacilityId(id);
    }

    private ProjectId project(Viewer viewer, String name) {
        return projects.create(viewer, name, null);
    }

    @Test
    void onlyAssembledContainersAreOfferedWithTheirPlaceAndTheAgeOfTheData() {
        var viewer = builder();
        var corporation = corporation(viewer);
        var named = asset(corporation, CONTAINER_TYPE, true, "Ishtar batch");
        asset(corporation, CONTAINER_TYPE, false, null);       // packaged
        asset(corporation, SHIP_TYPE, true, "A ship");
        var dataAt = Instant.parse("2026-12-30T23:40:56Z");
        jdbc.sql("""
                INSERT INTO corporation_fetch (corporation_id, kind, attempted_at, data_at)
                VALUES (:id, 'ASSETS', now(), :data)
                """).param("id", corporation).param("data", Timestamp.from(dataAt)).update();

        assertThat(containers.available(viewer)).singleElement().satisfies(choice -> {
            assertThat(choice.container().itemId()).isEqualTo(named);
            assertThat(choice.container().name()).isEqualTo("Ishtar batch");
            assertThat(choice.container().placeName()).startsWith("Jita IV");
            assertThat(choice.container().solarSystemId()).isEqualTo(30000142);
            assertThat(choice.container().dataAt()).isEqualTo(dataAt);
            assertThat(choice.usedBy()).isNull();
            assertThat(choice.facilityKnown()).isFalse();
        });
    }

    @Test
    void aContainerIsOneLiveProjectsAndAnotherIsRefused() {
        var viewer = builder();
        var item = asset(corporation(viewer), CONTAINER_TYPE, true, "Box");
        var first = project(viewer, "First");
        var second = project(viewer, "Second");

        containers.link(viewer, first, item, null);
        containers.link(viewer, first, item, null);     // again changes nothing

        assertThat(containers.available(viewer)).singleElement()
                .satisfies(choice -> assertThat(choice.usedBy()).isEqualTo("First"));
        assertThatThrownBy(() -> containers.link(viewer, second, item, null))
                .isInstanceOf(ContainerTakenException.class);
        assertThat(containers.linked(viewer, first)).singleElement()
                .satisfies(link -> assertThat(link.found().itemId()).isEqualTo(item));

        containers.unlink(viewer, first, item);
        containers.link(viewer, second, item, null);
        assertThat(containers.linked(viewer, second)).hasSize(1);
    }

    @Test
    void anotherAccountNeitherSeesNorLinksTheContainersOrTheProject() {
        var owner = builder();
        var item = asset(corporation(owner), CONTAINER_TYPE, true, "Box");
        var mine = project(owner, "Mine");
        var other = builder();

        assertThat(containers.available(other)).isEmpty();
        assertThatThrownBy(() -> containers.link(other, mine, item, null)).isInstanceOf(ProjectNotFoundException.class);
        assertThatThrownBy(() -> containers.link(other, project(other, "Theirs"), item, null))
                .isInstanceOf(ContainerNotFoundException.class);
        assertThatThrownBy(() -> containers.linked(other, mine)).isInstanceOf(ProjectNotFoundException.class);
    }

    @Test
    void archivingFreesTheContainerAndRestoringTakesItBack() {
        var viewer = builder();
        var item = asset(corporation(viewer), CONTAINER_TYPE, true, "Box");
        var first = project(viewer, "First");
        containers.link(viewer, first, item, null);

        editing.archive(viewer, first);
        assertThat(containers.available(viewer)).singleElement()
                .satisfies(choice -> assertThat(choice.usedBy()).isNull());
        assertThat(containers.linked(viewer, first)).hasSize(1);

        assertThat(editing.restore(viewer, first)).isZero();
        assertThatThrownBy(() -> containers.link(viewer, project(viewer, "Second"), item, null))
                .isInstanceOf(ContainerTakenException.class);
    }

    @Test
    void restoringAProjectWhoseContainerWasTakenRestoresItWithoutThatLink() {
        var viewer = builder();
        var corporation = corporation(viewer);
        var taken = asset(corporation, CONTAINER_TYPE, true, "Taken");
        var kept = asset(corporation, CONTAINER_TYPE, true, "Kept");
        var first = project(viewer, "First");
        containers.link(viewer, first, taken, null);
        containers.link(viewer, first, kept, null);
        editing.archive(viewer, first);
        containers.link(viewer, project(viewer, "Second"), taken, null);

        assertThat(editing.restore(viewer, first)).isEqualTo(1);

        assertThat(containers.linked(viewer, first)).extracting(LinkedContainer::itemId).containsExactly(kept);
    }

    @Test
    void sayingWhichFacilityIsThereIsRememberedAndChangesNoCosting() {
        var viewer = builder();
        var item = asset(corporation(viewer), CONTAINER_TYPE, true, "Box");
        var facility = facility(viewer);
        var before = updatedAt(facility);

        containers.link(viewer, project(viewer, "First"), item, facility);

        assertThat(containers.available(viewer)).singleElement()
                .satisfies(choice -> assertThat(choice.facilityKnown()).isTrue());
        assertThat(updatedAt(facility)).isEqualTo(before);
    }

    private Instant updatedAt(FacilityId id) {
        return jdbc.sql("SELECT updated_at FROM facility WHERE public_id = :id").param("id", id.value())
                .query((rs, row) -> rs.getTimestamp("updated_at").toInstant()).single();
    }

    @Test
    void aContainerThatIsGoneStaysLinkedAndIsShownAsNotFound() {
        var viewer = builder();
        var item = asset(corporation(viewer), CONTAINER_TYPE, true, "Box");
        var first = project(viewer, "First");
        containers.link(viewer, first, item, null);

        // repackaged: the game gives it a new item id
        jdbc.sql("DELETE FROM corporation_asset WHERE item_id = :item").param("item", item).update();

        assertThat(containers.linked(viewer, first)).singleElement()
                .satisfies(link -> assertThat(link.found()).isNull());
    }
}
