package com.eveassist.watch.internal.background;

import com.eveassist.esi.CharacterAffiliation;
import com.eveassist.watch.internal.Layout;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The built-in templates, and the group template of this deployment if it has one. The group's files are kept on the
 * server and not in the repository; they are used for watched characters in the listed corporations or alliances. A
 * group file that cannot be read stops the start-up, so that a mistake shows at once and not at the first attack.
 */
@Component
class MessageTemplates {

    private final MessageTemplate full;
    private final MessageTemplate shorter;
    private final MessageTemplate groupFull;
    private final MessageTemplate groupShort;
    private final Set<Long> corporations;
    private final Set<Long> alliances;

    MessageTemplates(@Value("${eveassist.watch.group-template.full:}") String groupFull,
            @Value("${eveassist.watch.group-template.short:}") String groupShort,
            @Value("${eveassist.watch.group-template.corporations:}") Set<Long> corporations,
            @Value("${eveassist.watch.group-template.alliances:}") Set<Long> alliances) {
        this.full = builtIn("full");
        this.shorter = builtIn("short");
        this.groupFull = groupFull.isBlank() ? full : file(Path.of(groupFull.strip()));
        this.groupShort = groupShort.isBlank() ? shorter : file(Path.of(groupShort.strip()));
        this.corporations = corporations;
        this.alliances = alliances;
    }

    /** The template for a rule's layout; the group's when the watched character belongs to the group. */
    MessageTemplate of(Layout layout, Optional<CharacterAffiliation> watched) {
        var group = watched.map(a -> corporations.contains(a.corporationId())
                || a.allianceId() != null && alliances.contains(a.allianceId())).orElse(false);
        return switch (layout) {
            case FULL -> group ? groupFull : full;
            case SHORT -> group ? groupShort : shorter;
        };
    }

    private static MessageTemplate builtIn(String name) {
        try (var in = new ClassPathResource("watch/templates/" + name + ".txt").getInputStream()) {
            return MessageTemplate.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static MessageTemplate file(Path path) {
        try {
            return MessageTemplate.parse(Files.readString(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Attack watch: the group template " + path + " cannot be read", e);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Attack watch: the group template " + path + ", " + e.getMessage(), e);
        }
    }
}
