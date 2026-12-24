package com.eveassist.trading.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.trading.internal.MarketOrdersService;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
class MarketController {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    private final MarketOrdersService orders;

    MarketController(MarketOrdersService orders) {
        this.orders = orders;
    }

    /** Opening the page asks for a read; it shows what is stored at once and asks again until the read is done. */
    @GetMapping("/market")
    String page(Viewer viewer, Model model) {
        orders.refresh(viewer);
        fill(viewer, model);
        return "trading/orders";
    }

    /** The poll of a page that is waiting. It never starts a read, or the read would be restarted for ever. */
    @GetMapping("/market/status")
    String status(Viewer viewer, Model model) {
        fill(viewer, model);
        return "trading/orders :: content";
    }

    @PostMapping("/market/refresh")
    String refresh() {
        return "redirect:/market";
    }

    @PostMapping("/market/background/{id}")
    String background(Viewer viewer, @PathVariable UUID id, @RequestParam boolean on) {
        if (!orders.setBackground(viewer, id, on)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "redirect:/market";
    }

    private void fill(Viewer viewer, Model model) {
        model.addAttribute("view", orders.view(viewer));
        model.addAttribute("area", "market");
        model.addAttribute("utc", UTC);
    }
}
