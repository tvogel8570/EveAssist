package com.eveassist.inventory.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.inventory.internal.ShipService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

/** The page for one assembled ship, addressed by its item id. */
@Controller
@PreAuthorize("hasRole('USER')")
class ShipController {

    private final ShipService ships;

    ShipController(ShipService ships) {
        this.ships = ships;
    }

    /** Another account's ship, and an item that is not an assembled ship, are answered like an id that does not exist. */
    @GetMapping("/inventory/ship/{itemId}")
    ModelAndView ship(Viewer viewer, @PathVariable long itemId, Model model) {
        var ship = ships.ship(viewer, itemId);
        if (ship.isEmpty()) {
            return new ModelAndView("inventory/ship-not-found", HttpStatus.NOT_FOUND);
        }
        return new ModelAndView("inventory/ship").addObject("ship", ship.get());
    }
}
