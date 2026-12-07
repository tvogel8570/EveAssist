package com.eveassist.industry.internal.project.domain;

import com.eveassist.sde.TypeId;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Which decryptor an invented item's copies are made with (the developer, P2, 2026-12-05): the cheapest, worked out at each
 * costing, none, or one the user chose, for example because they hold a stock of it.
 *
 * @param decryptor the decryptor chosen, only and always for {@link Kind#CHOSEN}
 */
@ValueObject
public record DecryptorChoice(Kind kind, TypeId decryptor) {

    public enum Kind {
        CHEAPEST,
        NONE,
        CHOSEN
    }

    public static final DecryptorChoice CHEAPEST = new DecryptorChoice(Kind.CHEAPEST, null);
    public static final DecryptorChoice NONE = new DecryptorChoice(Kind.NONE, null);

    public DecryptorChoice {
        if (kind == null || (kind == Kind.CHOSEN) != (decryptor != null)) {
            throw new IllegalArgumentException("A decryptor is given when, and only when, one is chosen");
        }
    }

    public static DecryptorChoice chosen(TypeId decryptor) {
        return new DecryptorChoice(Kind.CHOSEN, decryptor);
    }
}
