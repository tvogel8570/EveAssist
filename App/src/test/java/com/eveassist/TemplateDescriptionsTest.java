package com.eveassist;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every page that names itself with an area title (an {@code <h1>} whose class has {@code area-title}) has a one-line description
 * right under it, a {@code <p>} whose text is a message that exists (the developer, 2026-12-06). The pages of one item (a plan, a
 * project, an analysis) name it with a kind label above the name and have no such title, so they are not covered. A new page is
 * covered as soon as it uses the area title, with no change here.
 */
class TemplateDescriptionsTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Pattern AREA_TITLE = Pattern.compile(
            "<h1\\b[^>]*\\bclass\\s*=\\s*\"[^\"]*\\barea-title\\b[^\"]*\"[^>]*>.*?</h1>\\s*(<[a-zA-Z][^>]*>)?", Pattern.DOTALL);
    private static final Pattern MESSAGE = Pattern.compile("^<p\\b[^>]*\\bth:text\\s*=\\s*\"#\\{([\\w.]+)[}(]");

    @Test
    void everyAreaTitleHasADescriptionUnderIt() throws IOException {
        var messages = new Properties();
        try (var in = Files.newBufferedReader(Path.of("src/main/resources/messages.properties"))) {
            messages.load(in);
        }
        var problems = new ArrayList<String>();
        int titles = 0;
        try (var files = Files.walk(TEMPLATES)) {
            for (var file : files.filter(p -> p.toString().endsWith(".html")).toList()) {
                var found = AREA_TITLE.matcher(Files.readString(file));
                while (found.find()) {
                    titles++;
                    var next = found.group(1) == null ? null : MESSAGE.matcher(found.group(1));
                    if (next == null || !next.find()) {
                        problems.add(TEMPLATES.relativize(file) + ": no description (a <p> with a message) right under the title");
                    } else if (!messages.containsKey(next.group(1))) {
                        problems.add(TEMPLATES.relativize(file) + ": the description's message " + next.group(1) + " does not exist");
                    }
                }
            }
        }
        assertThat(titles).as("area titles found: the pattern must still see the pages").isGreaterThanOrEqualTo(9);
        assertThat(problems).isEmpty();
    }
}
