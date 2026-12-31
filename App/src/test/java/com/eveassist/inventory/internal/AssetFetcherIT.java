package com.eveassist.inventory.internal;

import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.CharacterAsset;
import com.eveassist.identity.Viewer;
import com.eveassist.inventory.internal.AssetFetcher.Phase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@ExtendWith(OutputCaptureExtension.class)
class AssetFetcherIT extends IntegrationTest {

    static final String ASSETS_SCOPE = "esi-assets.read_assets.v1";
    static final String STRUCTURES_SCOPE = "esi-universe.read_structures.v1";

    @Autowired
    AssetFetcher fetcher;

    @Autowired
    JdbcClient jdbc;

    /** A linked character, written straight into the table, because the module under test never creates characters. */
    record Linked(UUID id, long eveId) {
    }

    private Linked link(Viewer viewer, String name, String state, String... scopes) {
        var id = UUID.randomUUID();
        var eveId = 2_000_000_000L + ThreadLocalRandom.current().nextInt(1_000_000_000);
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state)
                VALUES (:id, :owner, :eve, :name, 'hash', :scopes, :state)
                """)
                .param("id", id).param("owner", viewer.accountId().value()).param("eve", eveId).param("name", name)
                .param("scopes", scopes).param("state", state)
                .update();
        return new Linked(id, eveId);
    }

    private Linked linkActive(Viewer viewer, String name) {
        return link(viewer, name, "ACTIVE", ASSETS_SCOPE, STRUCTURES_SCOPE);
    }

    private static CharacterAsset stack(long itemId, int typeId, long quantity) {
        return new CharacterAsset(itemId, typeId, quantity, 60003760L, "station", "Hangar", false, null);
    }

    private int storedRows(UUID characterId) {
        return jdbc.sql("SELECT count(*) FROM character_asset WHERE character_id = :id").param("id", characterId)
                .query(Integer.class).single();
    }

    private void awaitIdle(Viewer viewer) {
        await().atMost(10, TimeUnit.SECONDS).until(() -> !fetcher.anyRunning(viewer));
    }

    private AssetFetcher.CharacterAssets statusOf(Viewer viewer, UUID characterId) {
        return fetcher.status(viewer).stream().filter(s -> s.characterId().equals(characterId)).findFirst()
                .orElseThrow();
    }

    @Test
    void storesTheAssetsAndRecordsTheFetch() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 1500),
                new CharacterAsset(2, 587, 1, 1034323745897L, "other", "Hangar", true, null),
                new CharacterAsset(3, 1000, 1, 2, "item", "Unlocked", true, true)));

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(3);
        var status = statusOf(viewer, character.id());
        assertThat(status.phase()).isEqualTo(Phase.CURRENT);
        assertThat(status.itemCount()).isEqualTo(3);
        assertThat(status.fetchedAt()).isNotNull();
        var row = jdbc.sql("SELECT * FROM character_asset WHERE character_id = :id AND item_id = 3")
                .param("id", character.id()).query().singleRow();
        assertThat(row).containsEntry("location_id", 2L).containsEntry("location_type", "item")
                .containsEntry("blueprint_copy", true).containsEntry("is_singleton", true);
        assertThat(jdbc.sql("SELECT blueprint_copy FROM character_asset WHERE item_id = 1 AND character_id = :id")
                .param("id", character.id()).query(Boolean.class).optional()).isEmpty();
    }

    /**
     * The bug found on the live site: a character was removed (its rows deleted) and linked again, while ESI's stored ETag for it
     * stayed. Every fetch was then answered "unchanged", nothing was stored, and the page said "updated" over an empty list.
     */
    @Test
    void aCharacterWhoseEtagOutlivedItsRowsIsFetchedInFull() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Linked Again");
        esi.assetsUnchangedUntilForgotten(character.eveId(), List.of(stack(1, 34, 10), stack(2, 35, 20)));

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(2);
        assertThat(statusOf(viewer, character.id()).phase()).isEqualTo(Phase.CURRENT);
        assertThat(statusOf(viewer, character.id()).itemCount()).isEqualTo(2);
        assertThat(esi.forgottenCharacters()).containsExactly(character.eveId());
        assertThat(esi.assetsAsked()).containsExactly(character.eveId(), character.eveId());
    }

    @Test
    void anUnchangedAnswerStaysUnchangedOnceSomethingWasStored() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Steady");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        esi.assetsUnchanged(character.eveId());
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(1);
        assertThat(esi.forgottenCharacters()).isEmpty();
        assertThat(esi.assetsAsked()).hasSize(2);
    }

    @Test
    void aCharacterWithNoAssetsIsNotRetriedOnceItsEmptyListWasStored() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Empty Handed");
        esi.assetsOf(character.eveId(), List.of());
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        esi.assetsUnchanged(character.eveId());
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        // an empty list that was stored counts as stored: "unchanged" afterwards is the truth, and no entry is thrown away
        assertThat(storedRows(character.id())).isZero();
        assertThat(esi.forgottenCharacters()).isEmpty();
        assertThat(esi.assetsAsked()).hasSize(2);
    }

    @Test
    void eachFetchReplacesTheCharactersRowsAndKeepsNoHistory() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10), stack(2, 35, 20), stack(3, 36, 30)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        esi.assetsOf(character.eveId(), List.of(stack(2, 35, 5), stack(9, 37, 1)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        var items = jdbc.sql("SELECT item_id FROM character_asset WHERE character_id = :id ORDER BY item_id")
                .param("id", character.id()).query(Long.class).list();
        assertThat(items).containsExactly(2L, 9L);
        assertThat(statusOf(viewer, character.id()).itemCount()).isEqualTo(2);
    }

    @Test
    void storesMoreRowsThanOneBatch() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Big Hangar");
        var many = new ArrayList<CharacterAsset>();
        for (int i = 1; i <= 2_500; i++) {
            many.add(stack(i, 34 + i % 3, i));
        }
        esi.assetsOf(character.eveId(), many);

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(2_500);
    }

    @Test
    void keepsTheStoredRowsWhenEsiSaysTheCopyIsStillCurrent() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10), stack(2, 35, 20)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);
        var changedBefore = jdbc.sql("SELECT changed_at FROM character_fetch WHERE character_id = :id")
                .param("id", character.id()).query(java.sql.Timestamp.class).single();

        esi.assetsUnchanged(character.eveId());
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(2);
        var status = statusOf(viewer, character.id());
        assertThat(status.phase()).isEqualTo(Phase.CURRENT);
        assertThat(status.itemCount()).isEqualTo(2);
        var changedAfter = jdbc.sql("SELECT changed_at FROM character_fetch WHERE character_id = :id")
                .param("id", character.id()).query(java.sql.Timestamp.class).single();
        assertThat(changedAfter).isEqualTo(changedBefore);
    }

    @Test
    void keepsTheStoredRowsAndSaysSoWhenAFetchFails() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10), stack(2, 35, 20)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        esi.failAssets(character.eveId(), "ESI is throttling char-asset for another 9 s");
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(2);
        var status = statusOf(viewer, character.id());
        assertThat(status.phase()).isEqualTo(Phase.FAILED);
        assertThat(status.problem()).contains("throttling");
        assertThat(status.itemCount()).isEqualTo(2);
        assertThat(status.fetchedAt()).isNotNull();
    }

    @Test
    void recordsAFailureForACharacterThatWasNeverFetched() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.failAssets(character.eveId(), "ESI could not be reached");

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        var status = statusOf(viewer, character.id());
        assertThat(status.phase()).isEqualTo(Phase.FAILED);
        assertThat(status.fetchedAt()).isNull();
        assertThat(status.itemCount()).isNull();
    }

    @Test
    void doesNotAskEsiAboutACharacterThatNeedsAuthorizationOrLacksTheScope() {
        var viewer = viewerFor(newSub());
        var refused = link(viewer, "Refused", "NEEDS_REAUTHORIZATION", ASSETS_SCOPE);
        var noScope = link(viewer, "No Scope", "ACTIVE", STRUCTURES_SCOPE);

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(esi.assetsAsked()).isEmpty();
        assertThat(statusOf(viewer, refused.id()).phase()).isEqualTo(Phase.NEEDS_REAUTHORIZATION);
        assertThat(statusOf(viewer, noScope.id()).phase()).isEqualTo(Phase.MISSING_SCOPE);
    }

    @Test
    void neverFetchesOrShowsAnotherAccountsCharacters() {
        var other = viewerFor(newSub());
        var theirs = linkActive(other, "Theirs");
        esi.assetsOf(theirs.eveId(), List.of(stack(1, 34, 10)));
        var viewer = viewerFor(newSub());
        linkActive(viewer, "Mine");

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(esi.assetsAsked()).doesNotContain(theirs.eveId());
        assertThat(fetcher.status(viewer)).extracting(AssetFetcher.CharacterAssets::name).containsExactly("Mine");
        assertThat(storedRows(theirs.id())).isZero();
    }

    @Test
    void skipsACharacterThatIsAlreadyBeingFetched() throws Exception {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        var gate = new CountDownLatch(1);
        esi.holdAssetCalls(gate);

        fetcher.refresh(viewer);
        await().atMost(5, TimeUnit.SECONDS).until(() -> fetcher.anyRunning(viewer));
        assertThat(statusOf(viewer, character.id()).phase()).isEqualTo(Phase.RUNNING);
        fetcher.refresh(viewer);
        fetcher.refresh(viewer);
        gate.countDown();
        awaitIdle(viewer);

        assertThat(esi.assetsAsked()).containsExactly(character.eveId());
    }

    @Test
    void removingACharacterRemovesItsAssetsAndFetchRecord() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);

        jdbc.sql("DELETE FROM character WHERE public_id = :id").param("id", character.id()).update();

        assertThat(storedRows(character.id())).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM character_fetch WHERE character_id = :id")
                .param("id", character.id()).query(Integer.class).single()).isZero();
    }

    @Test
    void anUnexpectedFailureForACharacterThatWasRemovedIsHandledNotThrown() {
        var gone = new com.eveassist.characters.LinkedCharacter(UUID.randomUUID(), 2_100_000_001L, "Gone",
                java.util.Set.of(ASSETS_SCOPE), false);
        esi.throwOnAssets(new IllegalStateException("boom"));

        fetcher.fetch(gone);

        assertThat(storedRows(gone.id())).isZero();
    }

    @Test
    void anUnexpectedFailureIsRecordedForACharacterThatStillExists() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.throwOnAssets(new IllegalStateException("boom"));

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        var status = statusOf(viewer, character.id());
        assertThat(status.phase()).isEqualTo(Phase.FAILED);
        assertThat(status.problem()).contains("unexpectedly").doesNotContain("boom");
    }

    @Test
    void aFetchThatFindsItsCharacterGoneLeavesNothingBehind() {
        var viewer = viewerFor(newSub());
        var gone = new com.eveassist.characters.LinkedCharacter(UUID.randomUUID(), 2_100_000_000L, "Gone",
                java.util.Set.of(ASSETS_SCOPE), false);
        esi.assetsOf(gone.eveCharacterId(), List.of(stack(1, 34, 10)));

        fetcher.fetch(gone);

        assertThat(storedRows(gone.id())).isZero();
        assertThat(fetcher.status(viewer)).isEmpty();
    }

    // ---- container names

    private static CharacterAsset container(long itemId) {
        return new CharacterAsset(itemId, 1001, 1, 60003760L, "station", "Hangar", true, null);
    }

    private static CharacterAsset inside(long itemId, long containerId) {
        return new CharacterAsset(itemId, 34, 5, containerId, "item", "Unlocked", false, null);
    }

    private String nameOf(UUID characterId, long itemId) {
        return jdbc.sql("SELECT name FROM character_asset WHERE character_id = :id AND item_id = :item")
                .param("id", characterId).param("item", itemId).query(String.class).optional().orElse(null);
    }

    @Test
    void storesThePlayersNameForAContainerAndAsksOnlyAboutItemsThatHoldSomething() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10), container(12), stack(13, 34, 7)));
        esi.itemNamed(10, "Mining gear");
        esi.itemNamed(12, "Never asked: it holds nothing");

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(nameOf(character.id(), 10)).isEqualTo("Mining gear");
        assertThat(nameOf(character.id(), 11)).isNull();
        assertThat(nameOf(character.id(), 12)).isNull();
        assertThat(esi.namesAsked()).containsExactly(character.eveId() + ":[10]");
    }

    @Test
    void aFailedNamesCallStillStoresTheAssetsWithoutNames() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10)));
        esi.itemNamed(10, "Mining gear");
        esi.failNames("ESI is throttling char-asset for another 9 s");

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(storedRows(character.id())).isEqualTo(2);
        assertThat(nameOf(character.id(), 10)).isNull();
        assertThat(statusOf(viewer, character.id()).phase()).isEqualTo(Phase.CURRENT);
    }

    @Test
    void aFetchWithNothingThatHoldsAnythingAsksForNoNames() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10), stack(2, 35, 20)));

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(esi.namesAsked()).isEmpty();
    }

    // ---- the Refresh button asks for container names again

    private void fetchOnce(Viewer viewer, boolean rereadNames) {
        fetcher.refresh(viewer, rereadNames);
        awaitIdle(viewer);
    }

    @Test
    void refreshAsksForNamesAgainWhenTheListIsUnchangedAndAPlainOpeningDoesNot() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10)));
        esi.itemNamed(10, "Old name");
        fetchOnce(viewer, false);
        assertThat(nameOf(character.id(), 10)).isEqualTo("Old name");

        // renamed in game: the asset list is the same, so ESI says so
        esi.assetsUnchanged(character.eveId());
        esi.itemNamed(10, "New name");
        var callsBefore = esi.namesAsked().size();

        fetchOnce(viewer, false);
        assertThat(nameOf(character.id(), 10)).isEqualTo("Old name");
        assertThat(esi.namesAsked()).hasSize(callsBefore);

        fetchOnce(viewer, true);
        assertThat(nameOf(character.id(), 10)).isEqualTo("New name");
        assertThat(esi.namesAsked()).hasSize(callsBefore + 1);
        // the rows themselves were not replaced
        assertThat(storedRows(character.id())).isEqualTo(2);
    }

    /** ESI refuses a whole names call that has an Asset Safety Wrap (type 60) in it, on a reread as on a fetch. */
    @Test
    void refreshNeverAsksForTheNameOfAnAssetSafetyWrap() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        var wrap = new CharacterAsset(12, 60, 1, 60003760L, "station", "AssetSafety", true, null);
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10), wrap, inside(13, 12)));
        esi.itemNamed(10, "Mining gear");
        fetchOnce(viewer, false);

        esi.assetsUnchanged(character.eveId());
        fetchOnce(viewer, true);

        assertThat(esi.namesAsked()).hasSize(2).allMatch(asked -> asked.endsWith(":[10]"));
    }

    @Test
    void aNameThePlayerRemovedGoesAwayOnRefresh() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10)));
        esi.itemNamed(10, "Mining gear");
        fetchOnce(viewer, false);

        esi.assetsUnchanged(character.eveId());
        esi.itemUnnamed(10);
        fetchOnce(viewer, true);

        // ESI gave no name of its own for it any more, so the page falls back to the kind of container
        assertThat(nameOf(character.id(), 10)).isNull();
    }

    @Test
    void aFailedNamesCallOnRefreshKeepsTheNamesThatAreThere() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10)));
        esi.itemNamed(10, "Mining gear");
        fetchOnce(viewer, false);

        esi.assetsUnchanged(character.eveId());
        esi.failNames("ESI is throttling char-asset for another 9 s");
        fetchOnce(viewer, true);

        assertThat(nameOf(character.id(), 10)).isEqualTo("Mining gear");
        assertThat(statusOf(viewer, character.id()).phase()).isEqualTo(Phase.CURRENT);
    }

    @Test
    void allOfACharactersContainersAreAskedInOneCall() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10), container(12), inside(13, 12),
                container(14), inside(15, 14)));

        fetchOnce(viewer, false);
        assertThat(esi.namesAsked()).containsExactly(character.eveId() + ":[10, 12, 14]");

        esi.assetsUnchanged(character.eveId());
        fetchOnce(viewer, true);
        assertThat(esi.namesAsked()).hasSize(2).last().isEqualTo(character.eveId() + ":[10, 12, 14]");
    }

    @Test
    void refreshAsksNothingForACharacterWithNoContainers() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10)));
        fetchOnce(viewer, false);

        esi.assetsUnchanged(character.eveId());
        fetchOnce(viewer, true);

        assertThat(esi.namesAsked()).isEmpty();
    }

    @Test
    void aNameIsStoredExactlyAsTheplayerTypedItSpacesIncluded() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10), container(12), inside(13, 12)));
        esi.itemNamed(10, "   PI - T1 ");
        esi.itemNamed(12, " ");

        fetchOnce(viewer, false);

        assertThat(nameOf(character.id(), 10)).isEqualTo("   PI - T1 ");
        assertThat(nameOf(character.id(), 12)).isEqualTo(" ");
    }

    @Test
    void afterAFailedSaveTheCharactersCachedAnswerIsForgottenAndTheFailureShown() {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(stack(1, 34, 10)));
        fetcher.refresh(viewer);
        awaitIdle(viewer);
        // saving the new list fails: the same item id twice breaks the primary key
        esi.assetsOf(character.eveId(), List.of(stack(2, 35, 20), stack(2, 35, 20)));

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(esi.forgottenCharacters()).containsExactly(character.eveId());
        assertThat(statusOf(viewer, character.id()).phase()).isEqualTo(Phase.FAILED);
        assertThat(storedRows(character.id())).isEqualTo(1);
    }

    @Test
    void eachCharactersFetchIsARunOfItsOwn() {
        var viewer = viewerFor(newSub());
        linkActive(viewer, "First");
        linkActive(viewer, "Second");

        fetcher.refresh(viewer);
        awaitIdle(viewer);

        assertThat(esi.runs()).hasSize(2).doesNotHaveDuplicates()
                .allSatisfy(run -> assertThat(run).matches("asset-fetch [0-9a-f]{8}"));
    }

    @Test
    void anAssetFetchEsiDidNotAnswerIsWarnedAboutOnce(CapturedOutput output) {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.failAssets(character.eveId(), "ESI answered 500 for characters assets");

        fetchOnce(viewer, false);

        assertThat(esiFailures(output)).singleElement().asString()
                .contains("ESI fetch failed (character assets): ESI answered 500 for characters assets", "[asset-fetch ");
    }

    @Test
    void containerNamesEsiDidNotAnswerAreWarnedAbout(CapturedOutput output) {
        var viewer = viewerFor(newSub());
        var character = linkActive(viewer, "Alt One");
        esi.assetsOf(character.eveId(), List.of(container(10), inside(11, 10)));
        esi.failNames("ESI is throttling char-asset for another 9 s");

        fetchOnce(viewer, false);

        assertThat(esiFailures(output)).singleElement().asString()
                .contains("(names of a character's containers, asked for 1): ESI is throttling");

        esi.assetsUnchanged(character.eveId());
        fetchOnce(viewer, true);

        assertThat(esiFailures(output)).hasSize(2).last().asString()
                .contains("(names of a character's containers read again, asked for 1): ESI is throttling");
    }
}
