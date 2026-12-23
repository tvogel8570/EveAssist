package com.eveassist.secrets;

/** A secret as stored: ciphertext with its 96-bit nonce and the id of the key that encrypted it. */
public record SealedSecret(byte[] ciphertext, byte[] nonce, String keyId) {
}
