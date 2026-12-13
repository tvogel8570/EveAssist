package com.eveassist.watch.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A link put into a rule's messages. The URL is {@code https} and may use the placeholders below; the app writes it
 * into a message and never fetches it.
 */
public record LinkTemplate(String label, String url) {

    public static final List<String> PLACEHOLDERS =
            List.of("characterId", "corporationId", "allianceId", "systemId", "systemName");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z]+)}");

    /** Whether the label is short plain text and the URL is an https address with only known placeholders. */
    public boolean valid() {
        if (label == null || label.isBlank() || label.length() > 40 || url == null || url.length() > 300
                || label.chars().anyMatch(c -> "<>|&\n\r".indexOf(c) >= 0)) {
            return false;
        }
        var matcher = PLACEHOLDER.matcher(url);
        while (matcher.find()) {
            if (!PLACEHOLDERS.contains(matcher.group(1))) {
                return false;
            }
        }
        try {
            var parsed = new URI(PLACEHOLDER.matcher(url).replaceAll("x"));
            return "https".equals(parsed.getScheme()) && parsed.getHost() != null
                    && url.chars().noneMatch(c -> "<>| ".indexOf(c) >= 0);
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
