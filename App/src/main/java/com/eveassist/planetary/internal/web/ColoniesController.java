package com.eveassist.planetary.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.planetary.internal.application.ColonyOverview;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@PreAuthorize("hasRole('USER')")
class ColoniesController {

    private final ColonyOverview colonies;

    ColoniesController(ColonyOverview colonies) {
        this.colonies = colonies;
    }

    @GetMapping("/planetary/colonies")
    String colonies(Viewer viewer, Model model) {
        model.addAttribute("page", colonies.of(viewer));
        return "planetary/colonies";
    }
}
