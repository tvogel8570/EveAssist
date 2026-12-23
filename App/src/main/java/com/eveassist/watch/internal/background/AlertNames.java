package com.eveassist.watch.internal.background;

import com.eveassist.esi.CharacterAffiliation;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.StructureLookup;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The names an alert shows, from the SDE or ESI. Names asked from ESI are remembered, so that one attack's many alerts
 * do not ask again. A name that cannot be found is empty, and the message shows the id.
 */
@Component
class AlertNames {

    private static final int REMEMBERED = 2000;

    private record Affiliated(CharacterAffiliation affiliation, Instant until) {
    }

    /** Only watched characters are asked about, so this stays as small as their number. */
    private final Map<Long, Affiliated> affiliations = new ConcurrentHashMap<>();
    private final EsiClient esi;
    private final SdeService sde;
    private final Map<String, String> remembered = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > REMEMBERED;
        }
    });

    AlertNames(EsiClient esi, SdeService sde) {
        this.esi = esi;
        this.sde = sde;
    }

    /** A character, corporation or alliance. */
    Optional<String> publicName(long id) {
        return fromEsi("public:" + id, () -> {
            var answer = esi.publicNames(List.of(id));
            return answer.problem() == null ? Optional.ofNullable(answer.data().get(id)) : Optional.empty();
        });
    }

    /**
     * A character's corporation and alliance, asked again once ESI's cache time has passed. When ESI cannot say then,
     * the last known answer is kept, so that a group member's alert still uses the group's template.
     */
    Optional<CharacterAffiliation> affiliation(long characterId) {
        var known = affiliations.get(characterId);
        if (known != null && known.until().isAfter(Instant.now())) {
            return Optional.of(known.affiliation());
        }
        var answer = esi.characterAffiliation(characterId);
        if (answer.data() == null) {
            return Optional.ofNullable(known).map(Affiliated::affiliation);
        }
        affiliations.put(characterId, new Affiliated(answer.data(),
                answer.expires() == null ? Instant.now() : answer.expires()));
        return Optional.of(answer.data());
    }

    /** A structure's name, when the character may read structures and may dock there. */
    Optional<String> structure(long viaCharacter, long structureId) {
        return fromEsi("structure:" + structureId, () -> {
            var found = esi.structure(viaCharacter, structureId);
            return found.status() == StructureLookup.Status.FOUND ? Optional.of(found.name()) : Optional.empty();
        });
    }

    Optional<String> type(long typeId) {
        return typeId > 0 && typeId <= Integer.MAX_VALUE
                ? sde.itemType(new TypeId((int) typeId)).map(type -> type.name()) : Optional.empty();
    }

    Optional<String> system(long systemId) {
        return sde.solarSystem((int) systemId).map(system -> system.name());
    }

    Optional<String> place(long itemId) {
        return sde.celestialName(itemId);
    }

    private Optional<String> fromEsi(String key, java.util.function.Supplier<Optional<String>> read) {
        var known = remembered.get(key);
        if (known != null) {
            return Optional.of(known);
        }
        var found = read.get();
        found.ifPresent(name -> remembered.put(key, name));
        return found;
    }
}
