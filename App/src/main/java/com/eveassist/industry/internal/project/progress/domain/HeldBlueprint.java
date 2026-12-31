package com.eveassist.industry.internal.project.progress.domain;

import org.jmolecules.ddd.annotation.ValueObject;

/** A blueprint that counts for an item: an original, or a copy with the runs left on it. */
@ValueObject
public record HeldBlueprint(boolean original, int runs, int me, int te) {
}
