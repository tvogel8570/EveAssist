package com.eveassist.characters.internal.linking;

import com.eveassist.characters.CharacterNames;
import com.eveassist.identity.AccountId;
import com.eveassist.identity.Viewer;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCharacterNames implements CharacterNames {

    private final JdbcClient jdbc;

    JdbcCharacterNames(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Named> named(Viewer admin, Collection<UUID> characterIds) {
        if (characterIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT public_id, eve_character_id, name, owner_account_id FROM character
                WHERE public_id IN (:ids) ORDER BY name""")
                .param("ids", List.copyOf(characterIds))
                .query((rs, row) -> new Named(rs.getObject(1, UUID.class), rs.getLong(2), rs.getString(3),
                        new AccountId(rs.getObject(4, UUID.class))))
                .list();
    }
}
