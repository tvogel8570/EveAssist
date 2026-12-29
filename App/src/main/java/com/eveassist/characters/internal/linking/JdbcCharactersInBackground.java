package com.eveassist.characters.internal.linking;

import com.eveassist.characters.CharactersInBackground;
import com.eveassist.characters.Feature;
import com.eveassist.identity.AccountId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCharactersInBackground implements CharactersInBackground {

    private final JdbcClient jdbc;

    private final FeatureRepository features;

    JdbcCharactersInBackground(JdbcClient jdbc, FeatureRepository features) {
        this.jdbc = jdbc;
        this.features = features;
    }

    @Override
    public Set<Feature> featuresOn(AccountId account) {
        return features.turnedOn(account);
    }

    @Override
    public List<UUID> idsOf(AccountId account) {
        return jdbc.sql("SELECT public_id FROM character WHERE owner_account_id = ?").param(account.value())
                .query((rs, row) -> rs.getObject(1, UUID.class)).list();
    }

    @Override
    public Optional<Facts> find(UUID characterId) {
        return jdbc.sql("""
                SELECT owner_account_id, eve_character_id, name, scopes, state FROM character WHERE public_id = ?""")
                .param(characterId)
                .query((rs, row) -> new Facts(new AccountId(rs.getObject(1, UUID.class)), rs.getLong(2),
                        rs.getString(3), Set.of((String[]) rs.getArray(4).getArray()),
                        "NEEDS_REAUTHORIZATION".equals(rs.getString(5))))
                .optional();
    }

    @Override
    public List<Tracked> withFeature(Feature feature) {
        return jdbc.sql("""
                SELECT c.public_id, c.owner_account_id, c.eve_character_id, c.name, c.scopes, c.state
                FROM character c JOIN account_feature f ON f.owner_account_id = c.owner_account_id
                WHERE f.feature = ? ORDER BY c.id""")
                .param(feature.name())
                .query((rs, row) -> new Tracked(rs.getObject(1, UUID.class),
                        new Facts(new AccountId(rs.getObject(2, UUID.class)), rs.getLong(3), rs.getString(4),
                                Set.of((String[]) rs.getArray(5).getArray()),
                                "NEEDS_REAUTHORIZATION".equals(rs.getString(6)))))
                .list();
    }
}
