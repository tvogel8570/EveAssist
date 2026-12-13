package com.eveassist.esi;

/** The corporation a character is in, and that corporation's alliance, which is null when it has none. */
public record CharacterAffiliation(long corporationId, Long allianceId) {
}
