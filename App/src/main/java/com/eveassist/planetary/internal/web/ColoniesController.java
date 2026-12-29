package com.eveassist.planetary.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.planetary.internal.application.ColonyOverview;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@PreAuthorize("hasRole('USER')")
class ColoniesController {

    private final ColonyOverview colonies;

    ColoniesController(ColonyOverview colonies) {
        this.colonies = colonies;
    }

    @GetMapping("/planetary/colonies")
    String colonies(Viewer viewer, @RequestParam(required = false) UUID reading,
            @RequestParam(defaultValue = "0") long since, Model model) {
        var page = colonies.of(viewer);
        model.addAttribute("page", page);
        // the page asks again until the character has been read, and gives up after two minutes
        model.addAttribute("reading", page.readings().stream()
                .filter(read -> read.characterId().equals(reading) && read.minutesAgo() != null
                        && read.readAt().toEpochMilli() < since
                        && System.currentTimeMillis() - since < 120_000)
                .findFirst().orElse(null));
        model.addAttribute("since", since);
        return "planetary/colonies";
    }

    @PostMapping("/planetary/colonies/refresh")
    String refresh(Viewer viewer, @RequestParam UUID character) {
        var since = System.currentTimeMillis();
        colonies.refresh(viewer, character);
        return "redirect:/planetary/colonies?reading=" + character + "&since=" + since;
    }
}
