package com.eveassist.characters.internal.linking;

import java.util.UUID;
import com.eveassist.identity.Viewer;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The two addresses of the linking flow. Both are plain redirects, so they need no page of their own. */
@Controller
@PreAuthorize("hasRole('USER')")
class CharacterLinkController {

    private static final String STATE = "characters.link.state";
    private static final String THEN = "characters.link.then";

    private final CharacterLinking linking;

    CharacterLinkController(CharacterLinking linking) {
        this.linking = linking;
    }

    @GetMapping("/characters/link")
    String start(Viewer viewer, @RequestParam(name = "character", required = false) UUID character,
            @RequestParam(required = false) String then, HttpSession session) {
        var start = linking.start(viewer, character);
        if (start.isEmpty()) {
            return "redirect:/characters?linking=no-feature";
        }
        session.setAttribute(STATE, start.get().state());
        // the only other place to come back to is the character's alerts page: no address is taken from the request
        session.setAttribute(THEN, "alerts".equals(then) && character != null
                ? "/characters/" + character + "/alerts" : null);
        return "redirect:" + start.get().authorizeUrl();
    }

    @GetMapping("/characters/link/callback")
    String callback(Viewer viewer, HttpSession session, @RequestParam(required = false) String code,
            @RequestParam(required = false) String state, @RequestParam(required = false) String error) {
        var expected = (String) session.getAttribute(STATE);
        session.removeAttribute(STATE);
        var then = (String) session.getAttribute(THEN);
        session.removeAttribute(THEN);
        if (error != null || code == null) {
            return "redirect:/characters?linking=declined";
        }
        var completed = linking.complete(viewer, expected, state, code);
        var result = completed.result();
        // said before anything else: the character picked at EVE need not be the one whose page sent the browser there
        if (completed.lacking() != null) {
            return "redirect:/characters?linking=PERMISSION_MISSING&character=" + completed.lacking();
        }
        return then != null && (result == CharacterLinking.Result.LINKED || result == CharacterLinking.Result.RENEWED)
                ? "redirect:" + then + "?linked"
                : "redirect:/characters?linking=" + result;
    }
}
