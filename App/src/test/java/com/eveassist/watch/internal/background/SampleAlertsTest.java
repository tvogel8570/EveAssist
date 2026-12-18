package com.eveassist.watch.internal.background;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.eveassist.esi.CharacterAffiliation;
import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.Layout;
import com.eveassist.watch.internal.Ping;
import com.eveassist.watch.internal.ServiceType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Writes one sample of every alert, in both layouts, to {@value #FILE}, so that the wording and the links can be read
 * without waiting for an attack. The names and ids are made up, except the system's. With
 * {@code WATCH_GROUP_TEMPLATE_FULL} or {@code _SHORT} set, the samples use those group templates.
 */
class SampleAlertsTest {

    private static final String FILE = "target/sample-alerts.md";
    private static final long WATCHED = 90000001L;
    private static final long CORPORATION = 98000001L;
    private static final Instant AT = Instant.parse("2026-12-12T09:42:00Z");

    private static final String ATTACKER = """
            aggressorAllianceID: 99000002
            aggressorCorpID: 98000002
            aggressorID: 90000002
            """;

    private static final String OFFICE = ATTACKER + """
            planetID: 40000001
            planetTypeID: 2016
            solarSystemID: 30000142
            typeID: 2233
            """;

    private static final String STRUCTURE = """
            solarsystemID: 30000142
            structureID: 1000000000001
            structureTypeID: 35833
            """;

    private static final String STRUCTURE_ATTACKER = """
            allianceID: 99000002
            allianceName: Sample Raiders
            charID: 90000002
            corpLinkData:
            - showinfo
            - 2
            - 98000002
            corpName: Sample Hostiles
            """;

    private static final String TOWER = """
            moonID: 40000002
            solarSystemID: 30000142
            typeID: 16213
            """;

    /** A notification's text for each type. */
    private static String text(AlertType type) {
        return switch (type) {
            case POCO_ATTACKED -> OFFICE + "shieldLevel: 0.542\n";
            case POCO_REINFORCED -> OFFICE + "reinforceExitTime: 134416978880000000\n";
            case STRUCTURE_UNDER_ATTACK -> STRUCTURE + STRUCTURE_ATTACKER
                    + "shieldPercentage: 94.9\narmorPercentage: 100.0\nhullPercentage: 100.0\n";
            case STRUCTURE_LOST_SHIELDS, STRUCTURE_LOST_ARMOR -> STRUCTURE + "timestamp: 134416978880000000\n";
            case STRUCTURE_DESTROYED -> STRUCTURE;
            case STRUCTURE_FUEL -> STRUCTURE + "listOfTypesAndQty:\n- - 446\n  - 4247\n";
            case STRUCTURE_SERVICES_OFFLINE -> STRUCTURE + "listOfServiceModuleIDs:\n- 35894\n- 35878\n";
            case STRUCTURE_LOW_POWER, STRUCTURE_HIGH_POWER -> STRUCTURE;
            case STARBASE_ATTACKED -> TOWER + ATTACKER + "shieldValue: 0.983\narmorValue: 1.0\nhullValue: 1.0\n";
            case STARBASE_FUEL -> TOWER;
        };
    }

    @Test
    void writesASampleOfEveryAlert() throws IOException {
        var messages = new AlertMessage(names(), new MessageTemplates(setting("WATCH_GROUP_TEMPLATE_FULL"),
                setting("WATCH_GROUP_TEMPLATE_SHORT"), Set.of(CORPORATION), Set.of()));
        var out = new StringBuilder("# Sample attack alerts\n\n"
                + "Made-up names and ids. No real notification has been seen for Structure lost its armor, Structure"
                + " destroyed or Starbase fuel alert, so their fields are assumed.\n");

        for (var type : AlertType.values()) {
            for (var layout : Layout.values()) {
                var message = messages.write(new AlertMessage.Alert(type, AT, text(type), WATCHED, "Sample Alt",
                        Ping.EVERYONE, null, layout, false, false), new Markdown());
                assertThat(message).as("%s %s", type, layout).contains("Jita").doesNotContain("could not be read", "{");
                add(out, type + ", " + layout, message);
            }
        }
        add(out, "The extra lines: intro, late and missed", messages.write(new AlertMessage.Alert(
                AlertType.POCO_ATTACKED, AT, text(AlertType.POCO_ATTACKED), WATCHED, "Sample Alt", Ping.ACTIVE,
                "Form up on the office.", Layout.FULL, true, true), new Markdown()));
        add(out, "A notification that cannot be read", messages.write(new AlertMessage.Alert(
                AlertType.STRUCTURE_DESTROYED, AT, "", WATCHED, "Sample Alt", Ping.NONE, null, Layout.FULL, false,
                false), new Markdown()));

        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of(FILE), out);
    }

    private static void add(StringBuilder out, String heading, String message) {
        // two spaces end a line in Markdown, so the message keeps its lines
        out.append("\n## ").append(heading).append("\n\n").append(message.replace("\n", "  \n")).append('\n');
    }

    private static String setting(String name) {
        return Objects.requireNonNullElse(System.getenv(name), "");
    }

    private static AlertNames names() {
        var names = mock(AlertNames.class);
        var people = Map.of(CORPORATION, "Sample Industries", 90000002L, "Sample Attacker",
                98000002L, "Sample Hostiles", 99000002L, "Sample Raiders");
        var types = Map.of(2233L, "Customs Office", 35833L, "Fortizar", 16213L, "Caldari Control Tower",
                4247L, "Helium Fuel Block", 2016L, "Planet (Barren)",
                35894L, "Standup Market Hub I", 35878L, "Standup Manufacturing Plant I");
        var places = Map.of(40000001L, "Jita IV", 40000002L, "Jita IV - Moon 4");
        when(names.affiliation(anyLong())).thenReturn(Optional.of(new CharacterAffiliation(CORPORATION, null)));
        when(names.publicName(anyLong())).thenAnswer(call -> Optional.ofNullable(people.get(call.<Long>getArgument(0))));
        when(names.type(anyLong())).thenAnswer(call -> Optional.ofNullable(types.get(call.<Long>getArgument(0))));
        when(names.place(anyLong())).thenAnswer(call -> Optional.ofNullable(places.get(call.<Long>getArgument(0))));
        when(names.system(30000142L)).thenReturn(Optional.of("Jita"));
        when(names.structure(anyLong(), anyLong())).thenReturn(Optional.of("Jita - Sample Keep"));
        return names;
    }

    /** Markdown, so that the file shows bold text and links that can be clicked. */
    private static final class Markdown implements DestinationSender {

        @Override
        public ServiceType service() {
            return ServiceType.SLACK;
        }

        @Override
        public String text(String plain) {
            return plain;
        }

        @Override
        public String link(String url, String label) {
            return "[" + label + "](" + url + ")";
        }

        @Override
        public String strong(String text) {
            return "**" + text + "**";
        }

        @Override
        public String mention(Ping ping) {
            return switch (ping) {
                case EVERYONE -> "@channel";
                case ACTIVE -> "@here";
                case NONE -> "";
            };
        }

        @Override
        public SendResult send(String token, String channel, String message) {
            throw new UnsupportedOperationException();
        }
    }
}
