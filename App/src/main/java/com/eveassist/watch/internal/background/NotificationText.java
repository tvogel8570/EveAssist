package com.eveassist.watch.internal.background;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The fields of a notification's text, which is YAML with anchors and aliases. Only plain data is built. A field that
 * is missing or of another shape is simply absent.
 */
final class NotificationText {

    /** Fields of a fuel list: how many of which type. */
    record Fuel(long quantity, long typeId) {
    }

    /** Windows FILETIME counts 100 ns from 1601. */
    private static final long FILETIME_TO_UNIX_SECONDS = 11_644_473_600L;
    private static final long TICKS_PER_SECOND = 10_000_000L;

    private final Map<?, ?> fields;
    private final boolean readable;

    private NotificationText(Map<?, ?> fields, boolean readable) {
        this.fields = fields;
        this.readable = readable;
    }

    static NotificationText read(String text) {
        if (text == null || text.isBlank()) {
            return new NotificationText(Map.of(), false);
        }
        var options = new LoaderOptions();
        options.setMaxAliasesForCollections(20);
        options.setCodePointLimit(100_000);
        try {
            return new Yaml(new SafeConstructor(options)).<Object>load(text) instanceof Map<?, ?> map
                    ? new NotificationText(map, true)
                    : new NotificationText(Map.of(), false);
        } catch (RuntimeException e) {
            return new NotificationText(Map.of(), false);
        }
    }

    boolean readable() {
        return readable;
    }

    /** The first of these fields that holds a whole number. */
    Optional<Long> number(String... names) {
        for (var name : names) {
            if (fields.get(name) instanceof Number number) {
                return Optional.of(number.longValue());
            }
        }
        return Optional.empty();
    }

    Optional<Double> decimal(String name) {
        return fields.get(name) instanceof Number number ? Optional.of(number.doubleValue()) : Optional.empty();
    }

    Optional<String> string(String name) {
        return fields.get(name) instanceof String value && !value.isBlank() ? Optional.of(value) : Optional.empty();
    }

    /** A time given as a Windows FILETIME. */
    Optional<Instant> fileTime(String name) {
        return number(name).filter(ticks -> ticks > 0)
                .map(ticks -> Instant.ofEpochSecond(ticks / TICKS_PER_SECOND - FILETIME_TO_UNIX_SECONDS));
    }

    /** A length of time given in 100 ns units. */
    Optional<Duration> ticks(String name) {
        return number(name).map(ticks -> Duration.ofSeconds(ticks / TICKS_PER_SECOND));
    }

    /** The corporation id in a {@code corpLinkData} list: {@code [showinfo, 2, id]}. */
    Optional<Long> linkedCorporation() {
        return fields.get("corpLinkData") instanceof List<?> link && link.size() >= 3
                && link.get(2) instanceof Number id ? Optional.of(id.longValue()) : Optional.empty();
    }

    /** The whole numbers of a list, such as the type ids in {@code listOfServiceModuleIDs}. */
    List<Long> numbers(String name) {
        return fields.get(name) instanceof List<?> list
                ? list.stream().filter(Number.class::isInstance).map(item -> ((Number) item).longValue()).toList()
                : List.of();
    }

    /** The pairs of {@code listOfTypesAndQty}, each quantity then type id. */
    List<Fuel> fuel() {
        var found = new ArrayList<Fuel>();
        if (fields.get("listOfTypesAndQty") instanceof List<?> pairs) {
            for (var pair : pairs) {
                if (pair instanceof List<?> two && two.size() == 2 && two.get(0) instanceof Number quantity
                        && two.get(1) instanceof Number type) {
                    found.add(new Fuel(quantity.longValue(), type.longValue()));
                }
            }
        }
        return found;
    }
}
