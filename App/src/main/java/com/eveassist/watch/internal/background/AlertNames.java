package com.eveassist.watch.internal.background;

import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.StructureLookup;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The names an alert shows, from the SDE or ESI. Names asked from ESI are remembered, so that one attack's many alerts
 * do not ask again. A name that cannot be found is empty, and the message shows the id.
 */
@Component
class AlertNames {

    private static final int REMEMBERED = 2000;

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

    Optional<Long> corporationOf(long characterId) {
        var answer = esi.characterCorporationId(characterId);
        return answer.problem() == null && answer.outcome() == EsiResult.Outcome.UPDATED
                ? Optional.ofNullable(answer.data()) : Optional.empty();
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
