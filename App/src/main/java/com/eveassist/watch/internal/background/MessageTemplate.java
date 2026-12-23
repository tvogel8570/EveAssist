package com.eveassist.watch.internal.background;

import com.eveassist.watch.internal.DestinationSender;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A message template, in a form that belongs to no service:
 *
 * <ul>
 * <li>{@code {name}} is a placeholder, one of {@link #PLACEHOLDERS};
 * <li>{@code [label](https://…)} is a link, whose address may hold placeholders, which are URL-encoded there;
 * <li>{@code **text**} stands out;
 * <li>{@code <<text>>} is left out when a placeholder in it has no value;
 * <li>{@code \[ \] \{ \} \< \> \* \\} is that character as plain text, so that a message can have brackets around its links.
 * </ul>
 *
 * A line that has placeholders and gets no value for any of them is left out. A link whose address lacks a value is shown
 * as its label alone, or not at all when the label has no placeholder. Values are escaped as the service needs, so that a
 * name written by a player cannot ping or make a link.
 */
final class MessageTemplate {

    static final Set<String> PLACEHOLDERS = Set.of("ping", "intro", "title", "time", "late", "watched", "watchedId",
            "watchedCorp", "watchedCorpId", "what", "structureName", "place", "planetType", "system", "systemName", "systemId",
            "attacker", "attackerId", "attackerCorp", "attackerCorpId", "alliance", "allianceId", "noAlliance",
            "remaining", "until", "fuel", "services", "unreadable", "missed");

    private sealed interface Node {
    }

    private record Text(String text) implements Node {
    }

    private record Variable(String name) implements Node {
    }

    private record Link(List<Node> label, List<Node> address) implements Node {
    }

    private record Strong(List<Node> inside) implements Node {
    }

    private record Optionally(List<Node> inside) implements Node {
    }

    /** What rendering some nodes gave: the text, whether there was a placeholder, and whether each or any had a value. */
    private record Rendered(String text, boolean placeholders, boolean anyFilled, boolean anyMissing) {
    }

    private final List<List<Node>> lines;

    private MessageTemplate(List<List<Node>> lines) {
        this.lines = lines;
    }

    /** @throws IllegalArgumentException naming the line, when the template cannot be read */
    static MessageTemplate parse(String source) {
        var lines = new ArrayList<List<Node>>();
        var number = 0;
        for (var line : source.strip().lines().toList()) {
            number++;
            try {
                lines.add(new Parser(line).nodes(null));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("line " + number + ": " + e.getMessage(), e);
            }
        }
        return new MessageTemplate(lines);
    }

    String render(Map<String, String> values, DestinationSender sender) {
        var out = new ArrayList<String>();
        for (var line : lines) {
            var rendered = render(line, values, sender);
            if ((!rendered.placeholders() || rendered.anyFilled()) && !rendered.text().isBlank()) {
                out.add(rendered.text().stripTrailing());
            }
        }
        return String.join("\n", out);
    }

    private Rendered render(List<Node> nodes, Map<String, String> values, DestinationSender sender) {
        var text = new StringBuilder();
        var placeholders = false;
        var filled = false;
        var missing = false;
        for (var node : nodes) {
            var part = switch (node) {
                case Text literal -> new Rendered(sender.text(literal.text()), false, false, false);
                case Variable variable -> {
                    var value = values.getOrDefault(variable.name(), "");
                    // the ping is the service's own markup; everything else is text
                    var shown = "ping".equals(variable.name()) ? value : sender.text(value);
                    yield new Rendered(shown, true, !value.isEmpty(), value.isEmpty());
                }
                case Strong strong -> {
                    var inside = render(strong.inside(), values, sender);
                    yield new Rendered(inside.text().isEmpty() ? "" : sender.strong(inside.text()),
                            inside.placeholders(), inside.anyFilled(), inside.anyMissing());
                }
                case Optionally optionally -> {
                    var inside = render(optionally.inside(), values, sender);
                    yield inside.anyMissing() ? new Rendered("", true, false, false) : inside;
                }
                case Link link -> link(link, values, sender);
            };
            text.append(part.text());
            placeholders |= part.placeholders();
            filled |= part.anyFilled();
            missing |= part.anyMissing();
        }
        return new Rendered(text.toString(), placeholders, filled, missing);
    }

    private Rendered link(Link link, Map<String, String> values, DestinationSender sender) {
        var label = render(link.label(), values, sender);
        var address = new StringBuilder();
        for (var node : link.address()) {
            if (node instanceof Text literal) {
                address.append(literal.text());
            } else if (node instanceof Variable variable) {
                var value = values.getOrDefault(variable.name(), "");
                if (value.isEmpty()) {
                    return label.placeholders() ? label : new Rendered("", true, false, false);
                }
                address.append(URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20"));
            }
        }
        return new Rendered(label.text().isEmpty() ? "" : sender.link(address.toString(), label.text()),
                label.placeholders(), label.anyFilled(), label.anyMissing());
    }

    private static final class Parser {

        /** What a backslash may put in front of, to have it as plain text. */
        private static final String ESCAPABLE = "[]{}<>*\\";

        private final String line;
        private int at;

        private Parser(String line) {
            this.line = line;
        }

        private List<Node> nodes(String end) {
            var nodes = new ArrayList<Node>();
            var text = new StringBuilder();
            while (at < line.length()) {
                if (end != null && line.startsWith(end, at)) {
                    at += end.length();
                    flush(nodes, text);
                    return nodes;
                }
                if (line.charAt(at) == '\\' && at + 1 < line.length() && ESCAPABLE.indexOf(line.charAt(at + 1)) >= 0) {
                    text.append(line.charAt(at + 1));
                    at += 2;
                } else if (line.startsWith("**", at)) {
                    flush(nodes, text);
                    at += 2;
                    nodes.add(new Strong(nodes("**")));
                } else if (line.startsWith("<<", at)) {
                    flush(nodes, text);
                    at += 2;
                    nodes.add(new Optionally(nodes(">>")));
                } else if (line.charAt(at) == '[') {
                    flush(nodes, text);
                    at++;
                    var label = nodes("](");
                    nodes.add(new Link(label, address()));
                } else if (line.charAt(at) == '{') {
                    flush(nodes, text);
                    nodes.add(variable());
                } else {
                    text.append(line.charAt(at++));
                }
            }
            if (end != null) {
                throw new IllegalArgumentException("'" + end + "' is missing");
            }
            flush(nodes, text);
            return nodes;
        }

        private List<Node> address() {
            if (!line.startsWith("https://", at)) {
                throw new IllegalArgumentException("a link's address must start with https://");
            }
            var nodes = new ArrayList<Node>();
            var text = new StringBuilder();
            while (at < line.length() && line.charAt(at) != ')') {
                var c = line.charAt(at);
                if (c == '{') {
                    flush(nodes, text);
                    nodes.add(variable());
                } else if ("<>| ".indexOf(c) >= 0) {
                    throw new IllegalArgumentException("a link's address must not contain '" + c + "'");
                } else {
                    text.append(c);
                    at++;
                }
            }
            if (at >= line.length()) {
                throw new IllegalArgumentException("')' is missing");
            }
            at++;
            flush(nodes, text);
            return nodes;
        }

        private Variable variable() {
            var close = line.indexOf('}', at);
            var name = close < 0 ? "" : line.substring(at + 1, close);
            if (!PLACEHOLDERS.contains(name)) {
                throw new IllegalArgumentException("unknown placeholder at '" + line.substring(at) + "'");
            }
            at = close + 1;
            return new Variable(name);
        }

        private static void flush(List<Node> nodes, StringBuilder text) {
            if (!text.isEmpty()) {
                nodes.add(new Text(text.toString()));
                text.setLength(0);
            }
        }
    }
}
