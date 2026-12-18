package com.eveassist.watch.internal;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Alert rules. A method takes ids the caller has already checked to be the viewer's own. */
@Repository
public class RuleRepository {

    /** What a user sets on a rule. {@code intro} is null when there is none. */
    public record Settings(Set<AlertType> types, Ping ping, UUID destination, String channel, String intro,
            Layout layout) {
    }

    /** A rule with its state. */
    public record Rule(UUID id, UUID characterId, Settings settings, boolean stopped, Instant failingSince,
            String lastError, int waiting) {
    }

    private final JdbcClient jdbc;

    RuleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID create(UUID characterId, Settings settings) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO watch_rule (public_id, character_id, destination_id, types, ping, channel, intro, layout)
                SELECT ?, ?, id, ?, ?, ?, ?, ? FROM watch_destination WHERE public_id = ?""")
                .params(id, characterId, names(settings.types()), settings.ping().name(), settings.channel(),
                        settings.intro(), settings.layout().name(), settings.destination())
                .update();
        return id;
    }

    public void update(UUID ruleId, Settings settings) {
        jdbc.sql("""
                UPDATE watch_rule SET types = ?, ping = ?, channel = ?, intro = ?, layout = ?,
                    destination_id = (SELECT id FROM watch_destination WHERE public_id = ?)
                WHERE public_id = ?""")
                .params(names(settings.types()), settings.ping().name(), settings.channel(), settings.intro(),
                        settings.layout().name(), settings.destination(), ruleId)
                .update();
    }

    public void delete(UUID ruleId) {
        jdbc.sql("DELETE FROM watch_rule WHERE public_id = ?").param(ruleId).update();
    }

    /** Lets a stopped or waiting rule send at once. Its waiting alerts are kept and go out. */
    public void startAgain(UUID ruleId) {
        start("public_id = ?", ruleId);
    }

    /** The same for every rule that sends to a destination, for when its token was replaced. */
    public void startAgainForDestination(UUID destinationId) {
        start("destination_id = (SELECT id FROM watch_destination WHERE public_id = ?)", destinationId);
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
                SELECT r.public_id, r.character_id, r.types, r.ping, d.public_id AS destination, r.channel, r.intro,
                       r.layout, r.state, r.failing_since, r.last_error,
                       (SELECT count(*) FROM watch_delivery w WHERE w.rule_id = r.id AND w.state = 'WAITING') AS waiting
                FROM watch_rule r JOIN watch_destination d ON d.id = r.destination_id
                WHERE %s ORDER BY r.id""".formatted(where))
                .param("id", id)
                .query((rs, row) -> {
                    var types = Arrays.stream((String[]) rs.getArray("types").getArray())
                            .flatMap(name -> AlertType.ofEsi(name).stream())
                            .collect(Collectors.toCollection(() -> EnumSet.noneOf(AlertType.class)));
                    var failing = rs.getTimestamp("failing_since");
                    return new Rule(rs.getObject("public_id", UUID.class), rs.getObject("character_id", UUID.class),
                            new Settings(types, Ping.valueOf(rs.getString("ping")),
                                    rs.getObject("destination", UUID.class), rs.getString("channel"),
                                    rs.getString("intro"), Layout.valueOf(rs.getString("layout"))),
                            "STOPPED".equals(rs.getString("state")), failing == null ? null : failing.toInstant(),
                            rs.getString("last_error"), rs.getInt("waiting"));
                })
                .list();
    }

    private static String[] names(Set<AlertType> types) {
        return types.stream().map(AlertType::esiName).sorted().toArray(String[]::new);
    }
}
