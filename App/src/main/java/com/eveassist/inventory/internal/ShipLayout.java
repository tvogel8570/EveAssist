package com.eveassist.inventory.internal;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Turns what one assembled ship holds into the racks of the fitting window and the holds. An asset's location flag names
 * the slot or hold. A loaded charge has the same slot flag as its module, so the two are told apart by category.
 */
final class ShipLayout {

    static final int SHIP_CATEGORY = 6;
    static final int CHARGE_CATEGORY = 8;

    /** The racks in the fitting window's order, with the start of the flags of their slots. */
    enum RackKind {
        HIGH("HiSlot"), MED("MedSlot"), LOW("LoSlot"), RIG("RigSlot"), SUBSYSTEM("SubSystemSlot");

        private final String prefix;

        RackKind(String prefix) {
            this.prefix = prefix;
        }

        static RackKind of(String flag) {
            for (var kind : values()) {
                if (flag.startsWith(kind.prefix)) {
                    return kind;
                }
            }
            return null;
        }
    }

    /** The tactical destroyer's mode is an item to ESI, but it is not something the player put in the ship. */
    private static final String HIDDEN_FLAG = "HiddenModifiers";

    /** The holds that come first, in this order. The cargo hold comes last, and any other hold between, by its flag. */
    private static final List<String> FIRST_HOLDS = List.of("DroneBay", "FighterBay", "FighterTube");
    private static final String CARGO = "Cargo";

    /**
     * One asset in the ship, or in a container in it.
     *
     * @param parentId   the item that holds it: the ship, or a container in the ship
     * @param ownName    the name the player gave it, or null
     * @param unitVolume the volume of one: packaged unless it is assembled
     * @param highSlots  the slots a subsystem adds to its hull, 0 for anything else
     */
    record Part(long itemId, long parentId, String flag, int typeId, String typeName, String ownName, int categoryId,
            String categoryName, long quantity, boolean singleton, double unitVolume, int highSlots, int medSlots,
            int lowSlots) {
    }

    /** The slots of the hull itself. A strategic cruiser's high, medium and low slots all come from its subsystems. */
    record Hull(int high, int med, int low, int rig) {
    }

    /**
     * Same-type modules with the same charge, as one line.
     *
     * @param charge the loaded charge, or null
     * @param rounds how many of the charge are loaded in all of them together
     */
    record Module(String name, long count, String charge, long rounds) {
    }

    /**
     * @param max   the ship's slots, or null when they are not shown
     * @param empty the free slots, 0 when {@code max} is null
     */
    record Rack(RackKind kind, List<Module> modules, long fitted, Integer max, long empty) {
    }

    /**
     * @param shipId   the item id of an assembled ship in a hold, which has a page of its own, or null
     * @param contents what a container holds
     */
    record Line(String name, String ownName, long quantity, Long shipId, List<Line> contents) {
    }

    record Group(String category, List<Line> lines) {
    }

    /** @param volume what the items directly in the hold take up, in m³ */
    record Hold(String flag, double volume, List<Group> groups) {

        /** The volume as the page words it, such as {@code 1,500} or {@code 251.3}. */
        public String volumeText() {
            return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(volume);
        }
    }

    /** @param slotsUnknown true when more is fitted in a rack than the hull has slots, so no counts are shown */
    record Fit(List<Rack> racks, List<Hold> holds, boolean slotsUnknown) {
    }

    private ShipLayout() {
    }

    static Fit of(long shipId, Hull hull, List<Part> parts) {
        var slots = new LinkedHashMap<RackKind, Map<String, List<Part>>>();
        var held = new LinkedHashMap<String, List<Part>>();
        var contents = new LinkedHashMap<Long, List<Part>>();
        for (var part : parts.stream().sorted(Comparator.comparing(Part::flag).thenComparingLong(Part::itemId)).toList()) {
            if (part.parentId() != shipId) {
                contents.computeIfAbsent(part.parentId(), id -> new ArrayList<>()).add(part);
            } else if (!HIDDEN_FLAG.equals(part.flag())) {
                var rack = RackKind.of(part.flag());
                if (rack != null) {
                    slots.computeIfAbsent(rack, r -> new LinkedHashMap<>())
                            .computeIfAbsent(part.flag(), f -> new ArrayList<>()).add(part);
                } else {
                    // the tubes of a carrier are one hold each to ESI, and one hold to the player
                    var flag = part.flag().startsWith("FighterTube") ? "FighterTube" : part.flag();
                    held.computeIfAbsent(flag, f -> new ArrayList<>()).add(part);
                }
            }
        }
        var max = maxSlots(hull, slots);
        var overfitted = max.entrySet().stream()
                .anyMatch(entry -> slots.getOrDefault(entry.getKey(), Map.of()).size() > entry.getValue());
        var racks = new ArrayList<Rack>();
        for (var kind : RackKind.values()) {
            var inRack = slots.getOrDefault(kind, Map.of());
            var most = overfitted ? null : max.get(kind);
            if (inRack.isEmpty() && (most == null || most == 0)) {
                continue;
            }
            long fitted = inRack.size();
            racks.add(new Rack(kind, modules(inRack), fitted, most, most == null ? 0 : most - fitted));
        }
        var holds = held.entrySet().stream().sorted(Comparator.<Map.Entry<String, List<Part>>>comparingInt(
                        entry -> holdOrder(entry.getKey())).thenComparing(Map.Entry::getKey))
                .map(entry -> hold(entry.getKey(), entry.getValue(), contents)).toList();
        return new Fit(racks, holds, overfitted);
    }

    /** Subsystems have no count here: a strategic cruiser cannot be assembled without all of them. */
    private static Map<RackKind, Integer> maxSlots(Hull hull, Map<RackKind, Map<String, List<Part>>> slots) {
        var subsystems = slots.getOrDefault(RackKind.SUBSYSTEM, Map.of()).values().stream().flatMap(List::stream).toList();
        var max = new LinkedHashMap<RackKind, Integer>();
        max.put(RackKind.HIGH, hull.high() + subsystems.stream().mapToInt(Part::highSlots).sum());
        max.put(RackKind.MED, hull.med() + subsystems.stream().mapToInt(Part::medSlots).sum());
        max.put(RackKind.LOW, hull.low() + subsystems.stream().mapToInt(Part::lowSlots).sum());
        max.put(RackKind.RIG, hull.rig());
        return max;
    }

    private static List<Module> modules(Map<String, List<Part>> slots) {
        var merged = new LinkedHashMap<String, Module>();
        for (var slot : slots.values()) {
            var modules = slot.stream().filter(part -> part.categoryId() != CHARGE_CATEGORY).toList();
            var charges = slot.stream().filter(part -> part.categoryId() == CHARGE_CATEGORY).toList();
            if (modules.isEmpty()) {
                // a charge with no module in its slot has not been seen; showing it beats losing it
                modules = charges;
                charges = List.of();
            }
            var charge = charges.isEmpty() ? null
                    : charges.stream().map(Part::typeName).collect(Collectors.joining(", "));
            long rounds = charges.stream().mapToLong(Part::quantity).sum();
            for (var module : modules) {
                merged.merge(module.typeId() + "|" + charge, new Module(module.typeName(), 1, charge, rounds),
                        (a, b) -> new Module(a.name(), a.count() + b.count(), a.charge(), a.rounds() + b.rounds()));
            }
        }
        return List.copyOf(merged.values());
    }

    private static int holdOrder(String flag) {
        if (CARGO.equals(flag)) {
            return FIRST_HOLDS.size() + 1;
        }
        var at = FIRST_HOLDS.indexOf(flag);
        return at < 0 ? FIRST_HOLDS.size() : at;
    }

    private static Hold hold(String flag, List<Part> parts, Map<Long, List<Part>> contents) {
        var volume = parts.stream().mapToDouble(part -> part.unitVolume() * part.quantity()).sum();
        var categories = parts.stream().collect(Collectors.groupingBy(Part::categoryName, java.util.TreeMap::new,
                Collectors.toList()));
        var groups = categories.entrySet().stream()
                .map(entry -> new Group(entry.getKey(), lines(entry.getValue(), contents))).toList();
        return new Hold(flag, volume, groups);
    }

    /**
     * Identical stacks become one line. An item with a name of its own, with contents, or that is an assembled ship keeps
     * a line to itself.
     */
    private static List<Line> lines(List<Part> parts, Map<Long, List<Part>> contents) {
        var merged = new LinkedHashMap<String, Line>();
        for (var part : parts) {
            var inside = contents.getOrDefault(part.itemId(), List.of());
            var shipId = part.categoryId() == SHIP_CATEGORY && part.singleton() ? part.itemId() : null;
            var ownName = part.ownName() == null || part.ownName().isEmpty() ? null : part.ownName();
            var alone = shipId != null || ownName != null || !inside.isEmpty();
            var key = alone ? "item " + part.itemId() : "type " + part.typeId();
            var line = new Line(part.typeName(), ownName, part.quantity(), shipId,
                    inside.isEmpty() ? List.of() : lines(inside, contents));
            merged.merge(key, line, (a, b) -> new Line(a.name(), a.ownName(), a.quantity() + b.quantity(), a.shipId(),
                    a.contents()));
        }
        return merged.values().stream().sorted(Comparator.comparing(Line::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(line -> line.ownName() == null ? "" : line.ownName())).toList();
    }
}
