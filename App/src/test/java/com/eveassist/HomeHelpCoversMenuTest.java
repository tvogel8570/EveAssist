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
 * The home page's questions have a section for each item of the top menu (the developer, 2026-12-06): a menu item added to layout.html
 * needs a group of the same name in home.html, with a title and a first question in help.properties. The menu items for a visitor
 * (sign in, try a plan) are not areas of the tool and need none.
 */
class HomeHelpCoversMenuTest {

    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Pattern AREA = Pattern.compile("sec:authorize=\"hasRole\\('USER'\\)\" id=\"nav-(\\w+)\"");
    private static final Pattern GROUPS = Pattern.compile("arraySplit\\('([\\w,]+)'");

    @Test
    void everyMenuItemHasAGroupOfQuestionsWithAtLeastOneQuestion() throws IOException {
        var menu = AREA.matcher(Files.readString(RESOURCES.resolve("templates/layout.html"))).results().map(found -> found.group(1)).toList();
        var home = GROUPS.matcher(Files.readString(RESOURCES.resolve("templates/home.html")));
        assertThat(home.find()).as("the groups of home.html").isTrue();
        var groups = java.util.Arrays.asList(home.group(1).split(","));
        var help = new Properties();
        try (var in = Files.newBufferedReader(RESOURCES.resolve("help.properties"))) {
            help.load(in);
        }

        assertThat(menu).as("the menu items found in layout.html: the pattern must still see them").hasSizeGreaterThanOrEqualTo(8);
        var problems = new ArrayList<String>();
        for (var area : menu) {
            if (!groups.contains(area)) {
                problems.add(area + ": no group in home.html");
            } else if (!help.containsKey("home.faq." + area) || !help.containsKey("help.faq." + area + ".1.q")) {
                problems.add(area + ": no title or no first question in help.properties");
            }
        }
        assertThat(problems).isEmpty();
    }
}
