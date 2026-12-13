package com.eveassist.secrets.internal;

import javax.crypto.SecretKey;

/** Where the data key that encrypts stored secrets comes from: the environment in dev, a KMS-wrapped key later. */
interface DataKeyProvider {

    /** Stored with each secret, so that it can be decrypted after the key is rotated. */
    String keyId();

    SecretKey key(String keyId);
}
