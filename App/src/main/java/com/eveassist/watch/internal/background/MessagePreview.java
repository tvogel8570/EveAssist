package com.eveassist.watch.internal.background;

import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.Layout;
import com.eveassist.watch.internal.Ping;
import com.eveassist.watch.internal.ServiceType;
import java.util.LinkedHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * What a rule's message will look like, as HTML for its page: the template the watched character would get, filled with
 * an example attack. Every value and every piece of template text is escaped.
 */
@Component
public class MessagePreview {

    private final MessageTemplates templates;
    private final AlertNames names;

    MessagePreview(MessageTemplates templates, AlertNames names) {
        this.templates = templates;
        this.names = names;
    }

    public String html(long watchedCharacter, String watchedName, Layout layout, Ping ping, String intro) {
        var sender = new Html();
        var values = new LinkedHashMap<String, String>();
        values.put("ping", sender.mention(ping));
        values.put("intro", intro == null ? "" : intro.strip());
        values.put("title", "Customs office under attack");
        values.put("time", "2026.12.13 06:14 EVE");
        values.put("watched", watchedName);
        values.put("watchedId", Long.toString(watchedCharacter));
        var affiliation = names.affiliation(watchedCharacter);
        affiliation.ifPresent(a -> {
            values.put("watchedCorp", names.publicName(a.corporationId()).orElse("your corporation"));
            values.put("watchedCorpId", Long.toString(a.corporationId()));
        });
        values.put("what", "Customs Office");
        values.put("place", "Jita IV");
        values.put("system", "Jita");
        values.put("systemName", "Jita");
        values.put("systemId", "30000142");
        values.put("attacker", "An attacker");
        values.put("attackerId", "90000002");
        values.put("attackerCorp", "Their corporation");
        values.put("attackerCorpId", "98000002");
        values.put("noAlliance", "not in an alliance");
        values.put("remaining", "shield 54.2%");
        return templates.of(layout, affiliation).render(values, sender);
    }

    /** The template's forms as HTML. It sends nothing. */
    private static final class Html implements DestinationSender {

        @Override
        public ServiceType service() {
            return ServiceType.SLACK;
        }

        @Override
        public String text(String plain) {
            return HtmlUtils.htmlEscape(plain);
        }

        @Override
        public String link(String url, String label) {
            return "<a class=\"link\" target=\"_blank\" rel=\"noopener noreferrer\" href=\""
                    + HtmlUtils.htmlEscape(url) + "\">" + label + "</a>";
        }

        @Override
        public String strong(String text) {
            return "<strong>" + text + "</strong>";
        }

        @Override
        public String mention(Ping ping) {
            return switch (ping) {
                case EVERYONE -> "@channel";
                case ACTIVE -> "@here";
                case NONE -> "";
            };
        }

        @Override
        public SendResult send(String token, String channel, String message) {
            throw new UnsupportedOperationException();
        }
    }
}
