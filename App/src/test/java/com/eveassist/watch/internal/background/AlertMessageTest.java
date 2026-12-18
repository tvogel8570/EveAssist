package com.eveassist.watch.internal.background;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.Layout;
import com.eveassist.esi.CharacterAffiliation;
import com.eveassist.watch.internal.Ping;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The notification texts have the fields and shapes of real ones seen on 2026-12-12, with made-up ids. */
class AlertMessageTest {

    private static final Instant AT = Instant.parse("2026-12-12T09:42:00Z");

    private final AlertNames names = mock(AlertNames.class);
    private final DestinationSender slack = new PlainSender();
    private final AlertMessage messages = new AlertMessage(names, templates("", Set.of()));

    private static MessageTemplates templates(String groupFull, Set<Long> corporations) {
        return new MessageTemplates(groupFull, "", corporations, Set.of());
    }

    @BeforeEach
    void setUp() {
        when(names.publicName(anyLong())).thenReturn(Optional.empty());
        when(names.type(anyLong())).thenReturn(Optional.empty());
        when(names.system(anyLong())).thenReturn(Optional.empty());
        when(names.place(anyLong())).thenReturn(Optional.empty());
        when(names.structure(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(names.affiliation(anyLong())).thenReturn(Optional.empty());
    }

    private String write(AlertType type, String text) {
        return messages.write(alert(type, text, Layout.FULL), slack);
    }

    private static AlertMessage.Alert alert(AlertType type, String text, Layout layout) {
        return new AlertMessage.Alert(type, AT, text, 90000001L, "Watched Alt", Ping.EVERYONE, null, layout, false, false);
    }

    private static final String ATTACKED = """
            aggressorAllianceID: null
            aggressorCorpID: 98000002
            aggressorID: 90000002
            planetID: 40000001
            shieldLevel: 0.542
            solarSystemID: 30000142
            typeID: 2233
            """;

    @Test
    void aReinforcedCustomsOfficeSaysWhenItComesOutAndWhere() {
        when(names.type(2233L)).thenReturn(Optional.of("Customs Office"));
        when(names.place(40000001L)).thenReturn(Optional.of("Fixture I"));
        when(names.system(30000142L)).thenReturn(Optional.of("Jita"));

        var message = write(AlertType.POCO_REINFORCED, """
                aggressorAllianceID: null
                aggressorCorpID: 98000001
                aggressorID: 90000002
                planetID: 40000001
                planetTypeID: 13
                reinforceExitTime: 134416978880000000
                solarSystemID: 30000142
                typeID: 2233
                """);

        assertThat(message).startsWith("<!channel>\n*EveAssist alert: Customs office reinforced at 2026.12.12 09:42 EVE*")
                .contains("*Subject:* Customs Office at Fixture I in Jita [<https://zkillboard.com/system/30000142/|zKb>]")
                .contains("*Aggressor:* <https://zkillboard.com/character/90000002/|character 90000002> of "
                        + "<https://zkillboard.com/corporation/98000001/|corporation 98000001>, not in an alliance")
                .contains("*Reinforced until:* 2026.12.14 04:58 EVE");
    }

    @Test
    void aStructureUnderAttackReadsTheYamlWithItsAliasesAndPercentages() {
        var message = write(AlertType.STRUCTURE_UNDER_ATTACK, """
                allianceID: 99000001
                allianceName: Some Alliance
                armorPercentage: 100.0
                charID: 90000002
                corpLinkData:
                - showinfo
                - 2
                - 98000001
                corpName: Some <Corp>
                hullPercentage: 100.0
                shieldPercentage: 94.99706334504177
                solarsystemID: 30000142
                structureID: &id001 1000000000001
                structureShowInfoData:
                - showinfo
                - 35833
                - *id001
                structureTypeID: 35833
                """);

        assertThat(message).contains("*Remaining:* shield 95.0%, armor 100.0%, hull 100.0%")
                .contains("of <https://zkillboard.com/corporation/98000001/|Some &lt;Corp&gt;>, "
                        + "<https://zkillboard.com/alliance/99000001/|Some Alliance>");
    }

    @Test
    void lostShieldsTakesTheEndOfReinforcementFromTimestamp() {
        var message = write(AlertType.STRUCTURE_LOST_SHIELDS, """
                solarsystemID: 30000142
                structureTypeID: 35826
                timeLeft: 836395205771
                timestamp: 133569008330000000
                """);

        assertThat(message).contains("*Reinforced until:* 2024.04.06 18:13 EVE").doesNotContain("Aggressor");
    }

    @Test
    void fuelIsListedAsQuantityAndType() {
        when(names.type(4247L)).thenReturn(Optional.of("Helium Fuel Block"));

        var message = write(AlertType.STRUCTURE_FUEL, """
                listOfTypesAndQty:
                - - 446
                  - 4247
                solarsystemID: 30000142
                structureTypeID: 35833
                """);

        assertThat(message).contains("*Fuel listed:* 446 x Helium Fuel Block");
    }

    @Test
    void aRealFuelAlertSeenOn2026_12_13IsReadWithItsAnchorAndAlias() {
        when(names.type(4051L)).thenReturn(Optional.of("Nitrogen Fuel Block"));
        when(names.type(35836L)).thenReturn(Optional.of("Tatara"));
        when(names.system(31000460L)).thenReturn(Optional.of("J100640"));

        var message = write(AlertType.STRUCTURE_FUEL,
                "listOfTypesAndQty:\n- - 398\n  - 4051\nsolarsystemID: 31000460\nstructureID: &id001 1041689826767\n"
                        + "structureShowInfoData:\n- showinfo\n- 35836\n- *id001\nstructureTypeID: 35836\n");

        assertThat(message).contains("*EveAssist alert: Structure fuel alert at")
                .contains("*Subject:* Tatara in J100640 [<https://zkillboard.com/system/31000460/|zKb>]")
                .contains("*Fuel listed:* 398 x Nitrogen Fuel Block").doesNotContain("could not be read");
    }

    private static final String POWER = "solarsystemID: 31000788\nstructureID: &id001 1034790784445\n"
            + "structureShowInfoData:\n- showinfo\n- 35833\n- *id001\nstructureTypeID: 35833\n";

    @Test
    void realPowerAndServiceNotificationsSeenOn2026_11_03AreReadWithTheirTitles() {
        when(names.type(35833L)).thenReturn(Optional.of("Fortizar"));
        when(names.type(35894L)).thenReturn(Optional.of("Standup Market Hub I"));
        when(names.type(35878L)).thenReturn(Optional.of("Standup Manufacturing Plant I"));
        when(names.system(31000788L)).thenReturn(Optional.of("J-Fixture"));

        var low = write(AlertType.STRUCTURE_LOW_POWER, POWER);
        var high = write(AlertType.STRUCTURE_HIGH_POWER, POWER);
        var services = write(AlertType.STRUCTURE_SERVICES_OFFLINE,
                "listOfServiceModuleIDs:\n- 35894\n- 35878\n" + POWER);

        assertThat(low).contains("*EveAssist alert: Structure went low power at")
                .contains("*Subject:* Fortizar in J-Fixture [<https://zkillboard.com/system/31000788/|zKb>]")
                .doesNotContain("Remaining", "Fuel listed", "Services offline", "could not be read");
        assertThat(high).contains("*EveAssist alert: Structure went high power at").doesNotContain("Remaining");
        assertThat(services).contains("*EveAssist alert: Structure services offline at")
                .contains("*Services offline:* Standup Market Hub I, Standup Manufacturing Plant I");
    }

    @Test
    void servicesOfflineWithoutNamesFallsBackToTheTypeIds() {
        var services = write(AlertType.STRUCTURE_SERVICES_OFFLINE, "listOfServiceModuleIDs:\n- 35894\n" + POWER);

        assertThat(services).contains("*Services offline:* type 35894");
    }

    @Test
    void aStarbaseGivesFractionsAndItsMoon() {
        when(names.place(40000002L)).thenReturn(Optional.of("Fixture I - Moon 1"));

        var message = write(AlertType.STARBASE_ATTACKED, """
                aggressorID: 90000002
                armorValue: 1.0
                hullValue: 1.0
                moonID: 40000002
                shieldValue: 0.983091381041068
                solarSystemID: 30000142
                typeID: 27565
                """);

        assertThat(message).contains("at Fixture I - Moon 1").contains("shield 98.3%, armor 100.0%, hull 100.0%");
    }

    @Test
    void anUnreadableTextStillGivesAnAlert() {
        var message = write(AlertType.STRUCTURE_DESTROYED, "!!java.net.URL [\"http://x\"]");

        assertThat(message).contains("Structure destroyed").contains("Watched Alt")
                .contains("could not be read");
    }

    @Test
    void onlyAGroupMemberGetsTheGroupsLinks(@TempDir Path directory) throws Exception {
        var file = directory.resolve("group.txt");
        Files.writeString(file, "{title} in {system}<< [wiki](https://wiki.example.org/{systemName})>>");
        when(names.system(30000142L)).thenReturn(Optional.of("New Fixture"));
        var group = new AlertMessage(names, templates(file.toString(), Set.of(98000001L)));
        var attacked = alert(AlertType.POCO_ATTACKED, ATTACKED, Layout.FULL);

        when(names.affiliation(90000001L)).thenReturn(Optional.of(new CharacterAffiliation(98000001L, null)));
        assertThat(group.write(attacked, slack)).isEqualTo(
                "Customs office under attack in New Fixture <https://wiki.example.org/New%20Fixture|wiki>");

        when(names.affiliation(90000001L)).thenReturn(Optional.of(new CharacterAffiliation(98000009L, null)));
        assertThat(group.write(attacked, slack)).doesNotContain("wiki").contains("*Watched character:*");
    }

    @Test
    void theSubjectNamesThePlanetTypeInParentheses() {
        when(names.type(2233L)).thenReturn(Optional.of("Customs Office"));
        when(names.place(40000001L)).thenReturn(Optional.of("Fixture I"));
        when(names.system(30000142L)).thenReturn(Optional.of("Jita"));
        when(names.type(2016L)).thenReturn(Optional.of("Planet (Barren)"));
        when(names.type(73911L)).thenReturn(Optional.of("Planet (Scorched Barren)"));

        assertThat(write(AlertType.POCO_ATTACKED, ATTACKED + "planetTypeID: 2016\n"))
                .contains("*Subject:* Customs Office at Fixture I (Barren) in Jita [");
        assertThat(write(AlertType.POCO_ATTACKED, ATTACKED + "planetTypeID: 73911\n"))
                .contains("at Fixture I (Scorched Barren) in Jita");
        assertThat(write(AlertType.POCO_ATTACKED, ATTACKED + "planetTypeID: 99\n")).doesNotContain("()");
    }

    @Test
    void aTemplateCanWriteBracketsAndBracesAsText(@TempDir Path directory) throws Exception {
        var file = directory.resolve("group.txt");
        Files.writeString(file, "{title} in {system} \\[[zKb](https://zkb.example.org/{systemId}/), "
                + "[wiki](https://wiki.example.org/{systemName})\\] \\{not a placeholder\\}");
        when(names.system(30000142L)).thenReturn(Optional.of("New Fixture"));
        when(names.affiliation(90000001L)).thenReturn(Optional.of(new CharacterAffiliation(98000001L, null)));
        var group = new AlertMessage(names, templates(file.toString(), Set.of(98000001L)));

        assertThat(group.write(alert(AlertType.POCO_ATTACKED, ATTACKED, Layout.FULL), slack)).isEqualTo(
                "Customs office under attack in New Fixture [<https://zkb.example.org/30000142/|zKb>, "
                        + "<https://wiki.example.org/New%20Fixture|wiki>] {not a placeholder}");
    }

    @Test
    void theShortLayoutKeepsTheAttackerAndTheLinks() {
        var message = messages.write(alert(AlertType.POCO_ATTACKED, ATTACKED, Layout.SHORT), slack);

        assertThat(message.lines()).hasSizeLessThan(5);
        assertThat(message).contains("shield 54.2%").contains("*Attacker:* <https://zkillboard.com/character/90000002/|");
    }

    @Test
    void anIntroLineIsTextAndCannotPing() {
        var message = messages.write(new AlertMessage.Alert(AlertType.POCO_ATTACKED, AT, ATTACKED, 90000001L,
                "Watched Alt", Ping.NONE, "form up <!channel>", Layout.FULL, false, false), slack);

        assertThat(message).startsWith("form up &lt;!channel&gt;\n");
    }

    @Test
    void aTemplateThatCannotBeReadIsRefusedWithItsLine() {
        assertThatThrownBy(() -> MessageTemplate.parse("ok\n{nonsense}")).hasMessageContaining("line 2");
        assertThatThrownBy(() -> MessageTemplate.parse("[a](http://x)")).hasMessageContaining("https");
        assertThatThrownBy(() -> MessageTemplate.parse("**open")).hasMessageContaining("missing");
    }

    /** Slack's format, as the real sender writes it. */
    private static final class PlainSender implements DestinationSender {

        @Override
        public com.eveassist.watch.internal.ServiceType service() {
            return com.eveassist.watch.internal.ServiceType.SLACK;
        }

        @Override
        public String text(String plain) {
            return plain.replace("<", "&lt;").replace(">", "&gt;");
        }

        @Override
        public String link(String url, String label) {
            return "<" + url + "|" + label + ">";
        }

        @Override
        public String strong(String text) {
            return "*" + text + "*";
        }

        @Override
        public String mention(Ping ping) {
            return ping == Ping.EVERYONE ? "<!channel>" : "";
        }

        @Override
        public SendResult send(String token, String channel, String message) {
            throw new UnsupportedOperationException();
        }
    }
}
