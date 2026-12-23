package com.eveassist.secrets;

/**
 * Encrypts secrets for the database. The {@code context} says what the secret belongs to (for example a character id).
 * It is authenticated but not stored, so a ciphertext copied to another row does not decrypt there. Each kind of
 * secret needs its own form of context, so that one kind never decrypts as another. Failures never carry the secret.
 */
public interface SecretCipher {

    SealedSecret encrypt(String context, String secret);

    String decrypt(String context, SealedSecret stored);
}
