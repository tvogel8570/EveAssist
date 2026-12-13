package com.eveassist.watch.internal.background;

import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.LinkTemplate;
import com.eveassist.watch.internal.Ping;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Writes one alert. A name is followed by the rule's links that are about it: a template with {@code {characterId}}
 * after a character, {@code {corporationId}} after a corporation, {@code {allianceId}} after an alliance and a system
 * placeholder after a system. A template without placeholders goes on a line of its own.
 */
@Component
class AlertMessage {

    /** What a message is made from. */
    record Alert(AlertType type, Instant notifiedAt, String text, long watchedCharacter, String watchedName, Ping ping,
            List<LinkTemplate> links, boolean late, boolean missedBefore) {
    }

    private static final DateTimeFormatter EVE_TIME =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm 'EVE'").withZone(ZoneOffset.UTC);

    private final AlertNames names;

    AlertMessage(AlertNames names) {
        this.names = names;
    }

    String write(Alert alert, DestinationSender sender) {
        var fields = NotificationText.read(alert.text());
        var writer = new Writer(alert, sender);
        var mention = sender.mention(alert.ping());
        if (!mention.isEmpty()) {
            writer.line(mention);
        }
        writer.line(sender.strong("EveAssist alert: " + title(alert.type()) + " at " + EVE_TIME.format(alert.notifiedAt())
                + (alert.late() ? " (late)" : "")));
        var corporation = names.corporationOf(alert.watchedCharacter());
        writer.field("Watched character", writer.character(alert.watchedCharacter(), alert.watchedName())
                + corporation.map(id -> " of " + writer.corporation(id, null)).orElse(""));
        if (!fields.readable()) {
            writer.line("The notification's text could not be read.");
        } else {
            subject(writer, fields);
            aggressor(writer, fields);
            state(writer, fields);
        }
        var general = alert.links().stream().filter(link -> !link.url().contains("{"))
                .map(link -> sender.link(link.url(), sender.text(link.label()))).toList();
        if (!general.isEmpty()) {
            writer.field("Links", String.join(", ", general));
        }
        if (alert.missedBefore()) {
            writer.line("Note: some earlier notifications were missed, because EVE keeps only the newest.");
        }
        return writer.toString();
    }

    private static String title(AlertType type) {
        return switch (type) {
            case POCO_ATTACKED -> "Customs office under attack";
            case POCO_REINFORCED -> "Customs office reinforced";
            case STRUCTURE_UNDER_ATTACK -> "Structure under attack";
            case STRUCTURE_LOST_SHIELDS -> "Structure lost its shields";
            case STRUCTURE_LOST_ARMOR -> "Structure lost its armor";
            case STRUCTURE_DESTROYED -> "Structure destroyed";
            case STRUCTURE_FUEL -> "Structure fuel alert";
            case STARBASE_ATTACKED -> "Starbase under attack";
            case STARBASE_FUEL -> "Starbase fuel alert";
        };
    }

    /** What it is and where: the structure or customs office, its planet or moon, and the system. */
    private void subject(Writer writer, NotificationText fields) {
        var parts = new ArrayList<String>();
        fields.number("structureTypeID", "typeID").ifPresent(type ->
                parts.add(writer.plain(names.type(type).orElse("type " + type))));
        fields.number("structureID").ifPresent(id -> names.structure(writer.alert.watchedCharacter(), id)
                .ifPresent(name -> parts.add("\"" + writer.plain(name) + "\"")));
        fields.number("planetID", "moonID").ifPresent(place ->
                parts.add("at " + writer.plain(names.place(place).orElse("place " + place))));
        fields.number("solarSystemID", "solarsystemID").ifPresent(system ->
                parts.add("in " + writer.system(system)));
        if (!parts.isEmpty()) {
            writer.field("Subject", String.join(" ", parts));
        }
    }

    private void aggressor(Writer writer, NotificationText fields) {
        var character = fields.number("aggressorID", "charID");
        var corporation = fields.number("aggressorCorpID").or(fields::linkedCorporation);
        var alliance = fields.number("aggressorAllianceID", "allianceID");
        if (character.isEmpty() && corporation.isEmpty() && alliance.isEmpty()) {
            return;
        }
        var who = new StringBuilder(character.map(id -> writer.character(id, null)).orElse("unknown"));
        corporation.ifPresent(id -> who.append(" of ")
                .append(writer.corporation(id, fields.string("corpName").orElse(null))));
        who.append(", ").append(alliance.map(id -> writer.alliance(id, fields.string("allianceName").orElse(null)))
                .orElse("not in an alliance"));
        writer.field("Aggressor", who.toString());
    }

    /** What is left of it, when it comes out of reinforcement, and what fuel it names. */
    private void state(Writer writer, NotificationText fields) {
        var left = new LinkedHashMap<String, Double>();
        // orbital and starbase notifications give fractions of one, structure notifications percentages
        fields.decimal("shieldLevel").or(() -> fields.decimal("shieldValue")).ifPresent(v -> left.put("shield", v * 100));
        fields.decimal("armorValue").ifPresent(v -> left.put("armor", v * 100));
        fields.decimal("hullValue").ifPresent(v -> left.put("hull", v * 100));
        fields.decimal("shieldPercentage").ifPresent(v -> left.put("shield", v));
        fields.decimal("armorPercentage").ifPresent(v -> left.put("armor", v));
        fields.decimal("hullPercentage").ifPresent(v -> left.put("hull", v));
        if (!left.isEmpty()) {
            writer.field("Remaining", String.join(", ", left.entrySet().stream()
                    .map(e -> String.format(Locale.ROOT, "%s %.1f%%", e.getKey(), e.getValue())).toList()));
        }
        fields.fileTime("reinforceExitTime").or(() -> fields.fileTime("timestamp")).ifPresent(end ->
                writer.field("Reinforced until", EVE_TIME.format(end)));
        var fuel = fields.fuel().stream()
                .map(f -> f.quantity() + " x " + writer.plain(names.type(f.typeId()).orElse("type " + f.typeId())))
                .toList();
        if (!fuel.isEmpty()) {
            writer.field("Fuel listed", String.join(", ", fuel));
        }
    }

    /** The message as it grows, in the service's own format. */
    private final class Writer {

        private final Alert alert;
        private final DestinationSender sender;
        private final StringBuilder out = new StringBuilder();

        private Writer(Alert alert, DestinationSender sender) {
            this.alert = alert;
            this.sender = sender;
        }

        void line(String line) {
            out.append(out.isEmpty() ? "" : "\n").append(line);
        }

        void field(String name, String value) {
            line(sender.strong(name + ":") + " " + value);
        }

        String plain(String text) {
            return sender.text(text);
        }

        String character(long id, String known) {
            return named(known != null ? known : names.publicName(id).orElse("character " + id),
                    Map.of("characterId", Long.toString(id)));
        }

        String corporation(long id, String known) {
            return named(known != null ? known : names.publicName(id).orElse("corporation " + id),
                    Map.of("corporationId", Long.toString(id)));
        }

        String alliance(long id, String known) {
            return named(known != null ? known : names.publicName(id).orElse("alliance " + id),
                    Map.of("allianceId", Long.toString(id)));
        }

        String system(long id) {
            var name = names.system(id);
            var values = new LinkedHashMap<String, String>();
            values.put("systemId", Long.toString(id));
            name.ifPresent(n -> values.put("systemName", URLEncoder.encode(n, StandardCharsets.UTF_8)));
            return named(name.orElse("system " + id), values);
        }

        /** The name, followed by the links whose placeholders these values fill. */
        private String named(String name, Map<String, String> values) {
            var links = new ArrayList<String>();
            for (var template : alert.links()) {
                var url = template.url();
                for (var value : values.entrySet()) {
                    url = url.replace("{" + value.getKey() + "}", value.getValue());
                }
                if (!url.equals(template.url()) && !url.contains("{")) {
                    links.add(sender.link(url, sender.text(template.label())));
                }
            }
            return sender.text(name) + (links.isEmpty() ? "" : " [" + String.join(", ", links) + "]");
        }

        @Override
        public String toString() {
            return out.toString();
        }
    }
}
