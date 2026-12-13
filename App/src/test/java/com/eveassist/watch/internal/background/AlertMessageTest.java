package com.eveassist.watch.internal.background;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.LinkTemplate;
import com.eveassist.watch.internal.Ping;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The notification texts have the fields and shapes of real ones seen on 2026-12-12, with made-up ids. */
class AlertMessageTest {

    private static final Instant AT = Instant.parse("2026-12-12T09:42:00Z");

    private final AlertNames names = mock(AlertNames.class);
    private final DestinationSender slack = new PlainSender();
    private final AlertMessage messages = new AlertMessage(names);

    @BeforeEach
    void setUp() {
        when(names.publicName(anyLong())).thenReturn(Optional.empty());
        when(names.type(anyLong())).thenReturn(Optional.empty());
        when(names.system(anyLong())).thenReturn(Optional.empty());
        when(names.place(anyLong())).thenReturn(Optional.empty());
        when(names.structure(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(names.corporationOf(anyLong())).thenReturn(Optional.empty());
    }

    private String write(AlertType type, String text, List<LinkTemplate> links) {
        return messages.write(new AlertMessage.Alert(type, AT, text, 90000001L, "Watched Alt", Ping.EVERYONE, links,
                false, false), slack);
    }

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
                """, List.of());

        assertThat(message).startsWith("<!channel>\n*EveAssist alert: Customs office reinforced at 2026.12.12 09:42 EVE*")
                .contains("*Subject:* Customs Office at Fixture I in Jita")
                .contains("*Aggressor:* character 90000002 of corporation 98000001, not in an alliance")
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
                """, List.of(new LinkTemplate("zKb", "https://zkillboard.com/corporation/{corporationId}/")));

        assertThat(message).contains("*Remaining:* shield 95.0%, armor 100.0%, hull 100.0%")
                .contains("of Some &lt;Corp&gt; [<https://zkillboard.com/corporation/98000001/|zKb>], Some Alliance");
    }

    @Test
    void lostShieldsTakesTheEndOfReinforcementFromTimestamp() {
        var message = write(AlertType.STRUCTURE_LOST_SHIELDS, """
                solarsystemID: 30000142
                structureTypeID: 35826
                timeLeft: 836395205771
                timestamp: 133569008330000000
                """, List.of());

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
                """, List.of());

        assertThat(message).contains("*Fuel listed:* 446 x Helium Fuel Block");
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
                """, List.of());

        assertThat(message).contains("at Fixture I - Moon 1").contains("shield 98.3%, armor 100.0%, hull 100.0%");
    }

    @Test
    void anUnreadableTextStillGivesAnAlert() {
        var message = write(AlertType.STRUCTURE_DESTROYED, "!!java.net.URL [\"http://x\"]", List.of());

        assertThat(message).contains("Structure destroyed").contains("Watched Alt")
                .contains("could not be read");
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
