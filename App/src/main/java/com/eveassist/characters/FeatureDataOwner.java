package com.eveassist.characters;

import com.eveassist.identity.AccountId;

/**
 * A module that keeps data for a feature and must hear when the account turns it off. {@code characters} cannot depend on
 * the modules that read for its features, so each of those implements this.
 */
@org.jmolecules.architecture.hexagonal.SecondaryPort
public interface FeatureDataOwner {

    void turnedOff(AccountId account, Feature feature);
}
