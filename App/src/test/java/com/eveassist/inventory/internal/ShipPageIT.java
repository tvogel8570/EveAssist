package com.eveassist.inventory.internal;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.esi.CharacterAsset;
import com.eveassist.identity.Viewer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The page for one assembled ship: what it shows, who may see it, and how the inventory leads to it. */
@AutoConfigureMockMvc
class ShipPageIT extends IntegrationTest {

    private static final long JITA = 60003760L;
    private static final int HAULER = 1001;
    private static final int BLASTER = 990001;
    private static final int ANTIMATTER = 990002;
    private static final int DRONE = 990003;
    private static final int CONTAINER = 990005;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AssetRepository assets;

    @Autowired
    CorporationRepository corporations;

    /** Item ids are the game's, so each test takes its own range. */
    private final long ship = ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L);

    private UUID link(Viewer viewer, String name) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state)
                VALUES (:id, :owner, :eve, :name, 'hash', :scopes, 'ACTIVE')
                """)
                .param("id", id).param("owner", viewer.accountId().value())
                .param("eve", 2_000_000_000L + ThreadLocalRandom.current().nextInt(1_000_000_000)).param("name", name)
                .param("scopes", new String[] {"esi-assets.read_assets.v1"}).update();
        return id;
    }

    private static CharacterAsset item(long itemId, int typeId, long quantity, long location, String flag,
            boolean singleton) {
        return new CharacterAsset(itemId, typeId, quantity, location, "item", flag, singleton, null);
    }

    /** A hauler with two blasters (one loaded), drones, ammunition and a named container with loot in its cargo. */
    private List<CharacterAsset> fittedHauler() {
        return new ArrayList<>(List.of(
                item(ship, HAULER, 1, JITA, "Hangar", true),
                item(ship + 1, BLASTER, 1, ship, "HiSlot0", true),
                item(ship + 2, ANTIMATTER, 120, ship, "HiSlot0", false),
                item(ship + 3, DRONE, 5, ship, "DroneBay", false),
                item(ship + 4, ANTIMATTER, 1000, ship, "Cargo", false),
                item(ship + 5, CONTAINER, 1, ship, "Cargo", true),
                item(ship + 6, 34, 7, ship + 5, "Unlocked", false)));
    }

    private void store(UUID character, List<CharacterAsset> items, Map<Long, String> names) {
        assets.replace(character, items, names, Instant.parse("2026-12-11T09:42:00Z"));
    }

    private ResultActions open(String sub, long itemId) throws Exception {
        return mvc.perform(get("/inventory/ship/{id}", itemId).with(oidcLogin().idToken(token -> token.subject(sub))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private void assertNotFound(String sub, long itemId) throws Exception {
        open(sub, itemId).andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Ship not found")))
                .andExpect(content().string(not(containsString("Secret Name"))));
    }

    @Test
    void showsTheFittingTheHoldsAndTheirVolume() throws Exception {
        var sub = newSub();
        var character = link(viewerFor(sub), "Ava");
        store(character, fittedHauler(), Map.of(ship, "  Ratting <b>", ship + 5, "Loot"));

        open(sub, ship).andExpect(status().isOk())
                .andExpect(content().string(containsString("  Ratting &lt;b&gt;")))
                .andExpect(content().string(containsString("Assets as of 2026-12-11 09:42 UTC")))
                .andExpect(content().string(containsString("loaded: Test Antimatter")))
                .andExpect(content().string(containsString("×120")))
                // high 1 of 2, and the medium and low slots stay in view empty
                .andExpect(content().string(containsString(">1 / 2<")))
                .andExpect(content().string(containsString(">0 / 1<")))
                // five packaged drones of 10 m³, then 1000 rounds of 0.5 and an assembled container of 1000
                .andExpect(content().string(containsString(">50 m³ used<")))
                .andExpect(content().string(containsString(">1,500 m³ used<")))
                .andExpect(content().string(containsString("Tritanium")))
                .andExpect(content().string(containsString("Loot")))
                // back to the list as it was filtered, not to the whole inventory
                .andExpect(content().string(containsString("id=\"back-to-list\" class=\"link\" href=\"/inventory?resume=1\"")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void anotherAccountsShipIsNotFound() throws Exception {
        var owner = link(viewerFor(newSub()), "Owner");
        store(owner, fittedHauler(), Map.of(ship, "Secret Name"));
        var sub = newSub();
        var other = link(viewerFor(sub), "Other");
        store(other, List.of(), Map.of());

        assertNotFound(sub, ship);
    }

    @Test
    void aViewerWithoutCharactersFindsNothing() throws Exception {
        store(link(viewerFor(newSub()), "Owner"), fittedHauler(), Map.of(ship, "Secret Name"));
        var sub = newSub();
        viewerFor(sub);

        assertNotFound(sub, ship);
    }

    @Test
    void onlyAnAssembledShipHasAPage() throws Exception {
        var sub = newSub();
        var character = link(viewerFor(sub), "Ava");
        var items = fittedHauler();
        items.add(item(ship + 7, HAULER, 1, JITA, "Hangar", false));
        store(character, items, Map.of());

        assertNotFound(sub, ship + 1);
        assertNotFound(sub, ship + 5);
        assertNotFound(sub, ship + 7);
        assertNotFound(sub, ship + 999);
    }

    @Test
    void anotherAccountsItemsDoNotShowInTheViewersShip() throws Exception {
        var sub = newSub();
        store(link(viewerFor(sub), "Ava"), List.of(item(ship, HAULER, 1, JITA, "Hangar", true)), Map.of());
        // the same item id as the holder in another account's rows: they must not come along
        store(link(viewerFor(newSub()), "Other"),
                List.of(item(ship, HAULER, 1, JITA, "Hangar", true), item(ship + 4, ANTIMATTER, 1000, ship, "Cargo", false)),
                Map.of(ship, "Secret Name"));

        open(sub, ship).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Test Antimatter"))))
                .andExpect(content().string(not(containsString("Secret Name"))));
    }

    @Test
    void aCorporationsShipIsOnlySeenWhileTheCorporationFeatureIsOn() throws Exception {
        var sub = newSub();
        var viewer = viewerFor(sub);
        link(viewer, "Director");
        var corporation = UUID.randomUUID();
        jdbc.sql("INSERT INTO corporation (public_id, owner_account_id, eve_corporation_id, name, named_at) "
                        + "VALUES (:id, :owner, :eve, 'Corp', now())")
                .param("id", corporation).param("owner", viewer.accountId().value())
                .param("eve", 98_000_000L + ThreadLocalRandom.current().nextInt(1_000_000)).update();
        corporations.replace(corporation, fittedHauler(), Instant.now());

        assertNotFound(sub, ship);

        jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (:owner, :feature) ON CONFLICT DO NOTHING")
                .param("owner", viewer.accountId().value()).param("feature", Feature.CORPORATION_ASSETS.name()).update();

        open(sub, ship).andExpect(status().isOk())
                .andExpect(content().string(containsString("Test Blaster")));
    }

    @Test
    void aCarriedShipLeadsBackToTheShipThatHoldsIt() throws Exception {
        var sub = newSub();
        var character = link(viewerFor(sub), "Ava");
        // as the real data has it: an assembled frigate in a battleship's escape bay
        store(character, List.of(item(ship, HAULER, 1, JITA, "Hangar", true),
                        item(ship + 1, HAULER, 1, ship, "FrigateEscapeBay", true),
                        item(ship + 2, BLASTER, 1, ship + 1, "HiSlot0", true)),
                Map.of(ship, "Fat Orcinus", ship + 1, "Wee Gas Monster"));

        open(sub, ship + 1).andExpect(status().isOk())
                .andExpect(content().string(containsString("in the frigate escape bay of")))
                .andExpect(content().string(containsString("href=\"/inventory/ship/" + ship + "\"")))
                .andExpect(content().string(containsString(">Fat Orcinus<")))
                .andExpect(content().string(not(containsString("??"))));
        // the carrier lists the frigate with a link, and not what is fitted to it
        open(sub, ship).andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/inventory/ship/" + (ship + 1) + "\"")))
                .andExpect(content().string(not(containsString("Test Blaster"))))
                .andExpect(content().string(not(containsString("id=\"carrier\""))));
    }

    @Test
    void theDrillDownLinksToAssembledShipsAndToTheShipAnItemIsIn() throws Exception {
        var sub = newSub();
        var character = link(viewerFor(sub), "Ava");
        var items = fittedHauler();
        items.add(item(ship + 7, HAULER, 3, JITA, "Hangar", false));
        store(character, items, Map.of(ship, "Ratting"));
        var signedIn = oidcLogin().idToken(token -> token.subject(sub))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var link = "href=\"/inventory/ship/" + ship + "\"";

        // the ship itself, and the three packaged ones in the same hangar, which have no page
        mvc.perform(get("/inventory/item/{type}", HAULER).with(signedIn)).andExpect(status().isOk())
                .andExpect(content().string(containsString(link)))
                .andExpect(content().string(containsString(">Ratting<")))
                .andExpect(content().string(not(containsString("/inventory/ship/" + (ship + 7)))));
        // the Assembled ships view, and a row opened in it, with the same link and without the packaged ships
        var assembledShips = "?category=6&packaging=ASSEMBLED";
        mvc.perform(get("/inventory" + assembledShips).with(signedIn)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Test Hauler")))
                .andExpect(content().string(not(containsString("??"))));
        mvc.perform(get("/inventory/item/" + HAULER + assembledShips).with(signedIn)).andExpect(status().isOk())
                .andExpect(content().string(containsString(link)))
                .andExpect(content().string(containsString(">Ratting<")));
        // a fitted module leads to the ship it is fitted to
        mvc.perform(get("/inventory/item/{type}", BLASTER).with(signedIn))
                .andExpect(content().string(containsString(link)));
        // what is in a container in the ship leads nowhere: its line names the container
        mvc.perform(get("/inventory/item/{type}", 34).with(signedIn))
                .andExpect(content().string(not(containsString("/inventory/ship/"))));
    }
}
