package com.eveassist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * A doubled apostrophe is only right in a message that takes arguments, because only those go through MessageFormat.
 * Anywhere else the reader sees both.
 */
class MessageBundleTest {

    private static final Pattern ARGUMENT = Pattern.compile("\\{\\d");

    @Test
    void aMessageWithoutArgumentsHasNoDoubledApostrophe() {
        var doubled = new ArrayList<String>();
        for (var name : new String[] {"messages", "help"}) {
            var bundle = ResourceBundle.getBundle(name, Locale.ROOT);
            bundle.keySet().stream()
                    .filter(key -> bundle.getString(key).contains("''"))
                    .filter(key -> !ARGUMENT.matcher(bundle.getString(key)).find())
                    .forEach(doubled::add);
        }

        assertThat(doubled).isEmpty();
    }
}
