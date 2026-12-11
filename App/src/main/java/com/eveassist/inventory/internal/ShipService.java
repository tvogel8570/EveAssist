package com.eveassist.inventory.internal;

import com.eveassist.identity.Viewer;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;

/** One assembled ship of the viewer's: what is fitted to it and what it carries. */
@Service
public class ShipService {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    private final BrowseService browse;
    private final ShipQueries queries;
    private final MessageSource messages;

    ShipService(BrowseService browse, ShipQueries queries, MessageSource messages) {
        this.browse = browse;
        this.queries = queries;
        this.messages = messages;
    }

    /** Empty when the viewer has no assembled ship with this item id. */
    public Optional<ShipView> ship(Viewer viewer, long itemId) {
        var holders = browse.characters(viewer);
        if (holders.isEmpty()) {
            return Optional.empty();
        }
        return queries.ship(holders.keySet().toArray(UUID[]::new), itemId).map(ship -> {
            var fit = ShipLayout.of(ship.itemId(), ship.hull(), queries.parts(ship.holder(), ship.itemId()));
            var name = ship.name() == null || ship.name().isEmpty() ? ship.typeName() : ship.name();
            var titles = fit.holds().stream().collect(Collectors.toMap(ShipLayout.Hold::flag,
                    hold -> holdTitle(hold.flag())));
            var carrier = ship.carrier() == null ? null : new ShipView.Carrier(ship.carrier().itemId(),
                    ship.carrier().name(), holdTitle(ship.carrier().holdFlag()));
            var place = browse.placeName(ship.placeName(), String.valueOf(ship.locationId()));
            return new ShipView(name, ship.typeName(), ship.groupName(), holders.get(ship.holder()).name(), place,
                    ship.placeName() == null, text("inventory.held." + ship.held().name(), ship.held().name()),
                    queries.fetchedAt(ship.holder()).map(UTC::format).orElse(""), fit.racks(), fit.holds(),
                    fit.slotsUnknown(), titles, carrier);
        });
    }

    private String holdTitle(String flag) {
        return text("inventory.ship.hold." + flag, flag);
    }

    /** The wording for a key, or {@code otherwise}: a flag ESI adds later still shows, as ESI spells it. */
    private String text(String key, String otherwise) {
        return messages.getMessage(key, null, otherwise, LocaleContextHolder.getLocale());
    }
}
