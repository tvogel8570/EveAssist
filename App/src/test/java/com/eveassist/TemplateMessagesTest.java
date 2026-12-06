package com.eveassist;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every message (a daisyUI alert) in a template can be closed (issue #14): each has the shared close button of
 * fragments/dismiss.html, or a button of its own that app.js closes it with. Counted per template, since a template is
 * not well-formed XML: a template with more alerts than close buttons has a message that stays.
 */
class TemplateMessagesTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Pattern OPENING_TAG = Pattern.compile("<[a-zA-Z][^>]*>", Pattern.DOTALL);
    private static final Pattern CLASS = Pattern.compile("\\bclass\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern CLOSER = Pattern.compile("fragments/dismiss :: close|data-dismiss=\"alert\"");

    @Test
    void everyMessageHasACloseButton() throws IOException {
        var short_ = new ArrayList<String>();
        try (var files = Files.walk(TEMPLATES)) {
            for (var file : files.filter(p -> p.toString().endsWith(".html") && !p.endsWith("fragments/dismiss.html")).toList()) {
                var html = Files.readString(file);
                long alerts = OPENING_TAG.matcher(html).results().map(tag -> CLASS.matcher(tag.group()))
                        .filter(java.util.regex.Matcher::find)
                        .filter(css -> Arrays.asList(css.group(1).trim().split("\\s+")).contains("alert")).count();
                long closers = CLOSER.matcher(html).results().count();
                if (alerts != closers) {
                    short_.add(TEMPLATES.relativize(file) + ": " + alerts + " messages, " + closers + " close buttons");
                }
            }
        }
        assertThat(short_).as("templates whose messages and close buttons do not match").isEmpty();
    }

    @Test
    void theErrorToastIsHiddenWhenClosedSoThatTheNextErrorCanShowIt() throws IOException {
        var layout = Files.readString(TEMPLATES.resolve("layout.html"));

        assertThat(layout).containsPattern("id=\"error-toast\"[^>]*data-dismiss-keep");
    }
}
