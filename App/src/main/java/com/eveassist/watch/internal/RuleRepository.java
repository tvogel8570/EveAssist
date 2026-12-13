package com.eveassist.watch.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Alert rules. A method takes ids the caller has already checked: the viewer's own characters, or an admin's choice. */
@Repository
public class RuleRepository {

    /** What an admin sets on a rule. */
    public record Settings(Set<AlertType> types, Ping ping, String channel, List<LinkTemplate> links) {
    }

    /** A rule with its state. */
    public record Rule(UUID id, UUID characterId, Settings settings, boolean stopped, Instant failingSince,
            String lastError) {
    }

    private final JdbcClient jdbc;

    RuleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID create(UUID characterId, Settings settings) {
        var id = UUID.randomUUID();
        var key = jdbc.sql("""
                INSERT INTO watch_rule (public_id, character_id, types, ping, channel)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(id, characterId, names(settings.types()), settings.ping().name(), settings.channel())
                .query(Long.class).single();
        saveLinks(key, settings.links());
        return id;
    }

    public void update(UUID ruleId, Settings settings) {
        jdbc.sql("UPDATE watch_rule SET types = ?, ping = ?, channel = ? WHERE public_id = ?")
                .params(names(settings.types()), settings.ping().name(), settings.channel(), ruleId).update();
        var key = jdbc.sql("SELECT id FROM watch_rule WHERE public_id = ?").param(ruleId).query(Long.class).single();
        jdbc.sql("DELETE FROM watch_rule_link WHERE rule_id = ?").param(key).update();
        saveLinks(key, settings.links());
    }

    public void delete(UUID ruleId) {
        jdbc.sql("DELETE FROM watch_rule WHERE public_id = ?").param(ruleId).update();
    }

    /** Lets a stopped rule send again. Its waiting alerts are kept and go out. */
    public void startAgain(UUID ruleId) {
        start("public_id = ?", ruleId);
    }

    /** The same for every rule of a character, for when its user saved a new token. */
    public void startAgainForCharacter(UUID characterId) {
        start("character_id = ?", characterId);
    }

    private void start(String where, UUID id) {
        jdbc.sql("""
                UPDATE watch_delivery SET next_attempt_at = now(), attempts = 0
                WHERE state = 'WAITING' AND rule_id IN (SELECT id FROM watch_rule WHERE %s)""".formatted(where))
                .param(id).update();
        jdbc.sql("UPDATE watch_rule SET state = 'ACTIVE', failing_since = NULL, last_error = NULL WHERE " + where)
                .param(id).update();
    }

    public Optional<Rule> find(UUID ruleId) {
        return query("r.public_id = :id", ruleId).stream().findFirst();
    }

    public List<Rule> ofCharacters(Collection<UUID> characterIds) {
        return characterIds.isEmpty() ? List.of() : query("r.character_id IN (:id)", List.copyOf(characterIds));
    }

    private List<Rule> query(String where, Object id) {
        return jdbc.sql("""
                SELECT r.id, r.public_id, r.character_id, r.types, r.ping, r.channel, r.state, r.failing_since,
                       r.last_error
                FROM watch_rule r WHERE %s ORDER BY r.id""".formatted(where))
                .param("id", id)
                .query((rs, row) -> {
                    var types = java.util.Arrays.stream((String[]) rs.getArray("types").getArray())
                            .flatMap(name -> AlertType.ofEsi(name).stream())
                            .collect(Collectors.toCollection(() -> java.util.EnumSet.noneOf(AlertType.class)));
                    var failing = rs.getTimestamp("failing_since");
                    return new Rule(rs.getObject("public_id", UUID.class), rs.getObject("character_id", UUID.class),
                            new Settings(types, Ping.valueOf(rs.getString("ping")), rs.getString("channel"),
                                    links(rs.getLong("id"))),
                            "STOPPED".equals(rs.getString("state")), failing == null ? null : failing.toInstant(),
                            rs.getString("last_error"));
                })
                .list();
    }

    private List<LinkTemplate> links(long rule) {
        return jdbc.sql("SELECT label, url FROM watch_rule_link WHERE rule_id = ? ORDER BY position").param(rule)
                .query((rs, row) -> new LinkTemplate(rs.getString(1), rs.getString(2))).list();
    }

    private void saveLinks(long rule, List<LinkTemplate> links) {
        var position = 0;
        for (var link : new ArrayList<>(links)) {
            jdbc.sql("INSERT INTO watch_rule_link (rule_id, position, label, url) VALUES (?, ?, ?, ?)")
                    .params(rule, position++, link.label(), link.url()).update();
        }
    }

    private static String[] names(Set<AlertType> types) {
        return types.stream().map(AlertType::esiName).sorted().toArray(String[]::new);
    }
}
