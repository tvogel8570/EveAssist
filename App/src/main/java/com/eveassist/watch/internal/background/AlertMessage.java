package com.eveassist.watch.internal.background;

import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.Layout;
import com.eveassist.watch.internal.Ping;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Gathers the values of one alert and puts them into the template its rule chose. */
@Component
class AlertMessage {

    /** What a message is made from. */
    record Alert(AlertType type, Instant notifiedAt, String text, long watchedCharacter, String watchedName, Ping ping,
            String intro, Layout layout, boolean late, boolean missedBefore) {
    }

    private static final DateTimeFormatter EVE_TIME =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm 'EVE'").withZone(ZoneOffset.UTC);

    private final AlertNames names;
    private final MessageTemplates templates;

    AlertMessage(AlertNames names, MessageTemplates templates) {
        this.names = names;
        this.templates = templates;
    }

    String write(Alert alert, DestinationSender sender) {
        var values = new LinkedHashMap<String, String>();
        values.put("ping", sender.mention(alert.ping()));
        put(values, "intro", alert.intro());
        values.put("title", title(alert.type()));
        values.put("time", EVE_TIME.format(alert.notifiedAt()));
        values.put("late", alert.late() ? " (late)" : "");
        values.put("watched", alert.watchedName());
        values.put("watchedId", Long.toString(alert.watchedCharacter()));
        var affiliation = names.affiliation(alert.watchedCharacter());
        affiliation.ifPresent(a -> {
            values.put("watchedCorp", corporationName(a.corporationId()));
            values.put("watchedCorpId", Long.toString(a.corporationId()));
        });
        var fields = NotificationText.read(alert.text());
        if (fields.readable()) {
            subject(values, fields, alert.watchedCharacter());
            attacker(values, fields);
            state(values, fields);
        } else {
            values.put("unreadable", "The notification's text could not be read.");
        }
        if (alert.missedBefore()) {
            values.put("missed", "Note: some earlier notifications were missed, because EVE keeps only the newest.");
        }
        return templates.of(alert.layout(), affiliation).render(values, sender);
    }

    private static void put(Map<String, String> values, String name, String value) {
        if (value != null) {
            values.put(name, value);
        }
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
            case STRUCTURE_SERVICES_OFFLINE -> "Structure services offline";
            case STRUCTURE_LOW_POWER -> "Structure went low power";
            case STRUCTURE_HIGH_POWER -> "Structure went high power";
            case STARBASE_ATTACKED -> "Starbase under attack";
            case STARBASE_FUEL -> "Starbase fuel alert";
        };
    }

    /** What it is and where: the structure or customs office, its planet or moon, and the system. */
    private void subject(Map<String, String> values, NotificationText fields, long watched) {
        fields.number("structureTypeID", "typeID")
                .ifPresent(type -> values.put("what", names.type(type).orElse("type " + type)));
        fields.number("structureID").ifPresent(id ->
                names.structure(watched, id).ifPresent(name -> values.put("structureName", name)));
        fields.number("planetID", "moonID")
                .ifPresent(place -> values.put("place", names.place(place).orElse("place " + place)));
        fields.number("planetTypeID")
                .flatMap(names::type).map(AlertMessage::inParentheses)
                .ifPresent(planetType -> values.put("planetType", planetType));
        fields.number("solarSystemID", "solarsystemID").ifPresent(system -> {
            var name = names.system(system);
            values.put("systemId", Long.toString(system));
            values.put("system", name.orElse("system " + system));
            name.ifPresent(n -> values.put("systemName", n));
        });
    }

    /** "Barren" from the SDE's type name "Planet (Barren)"; empty when the name has no parentheses. */
    private static String inParentheses(String typeName) {
        var open = typeName.indexOf('(');
        var close = typeName.lastIndexOf(')');
        return open >= 0 && close > open ? typeName.substring(open + 1, close) : "";
    }

    private void attacker(Map<String, String> values, NotificationText fields) {
        var character = fields.number("aggressorID", "charID");
        var corporation = fields.number("aggressorCorpID").or(fields::linkedCorporation);
        var alliance = fields.number("aggressorAllianceID", "allianceID");
        if (character.isEmpty() && corporation.isEmpty() && alliance.isEmpty()) {
            return;
        }
        values.put("attacker", character.map(id -> names.publicName(id).orElse("character " + id)).orElse("unknown"));
        character.ifPresent(id -> values.put("attackerId", Long.toString(id)));
        corporation.ifPresent(id -> {
            values.put("attackerCorp", fields.string("corpName").orElseGet(() -> corporationName(id)));
            values.put("attackerCorpId", Long.toString(id));
        });
        alliance.ifPresentOrElse(id -> {
            values.put("alliance", fields.string("allianceName")
                    .orElseGet(() -> names.publicName(id).orElse("alliance " + id)));
            values.put("allianceId", Long.toString(id));
        }, () -> values.put("noAlliance", "not in an alliance"));
    }

    private String corporationName(long id) {
        return names.publicName(id).orElse("corporation " + id);
    }

    /** What is left of it, when it comes out of reinforcement, and what fuel or services it names. */
    private void state(Map<String, String> values, NotificationText fields) {
        var left = new LinkedHashMap<String, Double>();
        // orbital and starbase notifications give fractions of one, structure notifications percentages
        fields.decimal("shieldLevel").or(() -> fields.decimal("shieldValue")).ifPresent(v -> left.put("shield", v * 100));
        fields.decimal("armorValue").ifPresent(v -> left.put("armor", v * 100));
        fields.decimal("hullValue").ifPresent(v -> left.put("hull", v * 100));
        fields.decimal("shieldPercentage").ifPresent(v -> left.put("shield", v));
        fields.decimal("armorPercentage").ifPresent(v -> left.put("armor", v));
        fields.decimal("hullPercentage").ifPresent(v -> left.put("hull", v));
        values.put("remaining", String.join(", ", left.entrySet().stream()
                .map(e -> String.format(Locale.ROOT, "%s %.1f%%", e.getKey(), e.getValue())).toList()));
        fields.fileTime("reinforceExitTime").or(() -> fields.fileTime("timestamp"))
                .ifPresent(end -> values.put("until", EVE_TIME.format(end)));
        values.put("fuel", String.join(", ", fields.fuel().stream()
                .map(f -> f.quantity() + " x " + names.type(f.typeId()).orElse("type " + f.typeId()))
                .toList()));
        values.put("services", String.join(", ", fields.numbers("listOfServiceModuleIDs").stream()
                .map(id -> names.type(id).orElse("type " + id)).toList()));
    }
}
