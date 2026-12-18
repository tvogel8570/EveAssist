package com.eveassist.characters.internal.tokens;

import com.eveassist.secrets.SealedSecret;
import com.eveassist.secrets.SecretCipher;

/**
 * Encrypts refresh tokens. The character id is the context, so a ciphertext copied to another character's row does not
 * decrypt.
 */
public class TokenCipher {

    private final SecretCipher cipher;

    public TokenCipher(SecretCipher cipher) {
        this.cipher = cipher;
    }

    public EncryptedToken encrypt(long eveCharacterId, String refreshToken) {
        var sealed = cipher.encrypt(Long.toString(eveCharacterId), refreshToken);
        return new EncryptedToken(sealed.ciphertext(), sealed.nonce(), sealed.keyId());
    }

    public String decrypt(long eveCharacterId, EncryptedToken stored) {
        try {
            return cipher.decrypt(Long.toString(eveCharacterId),
                    new SealedSecret(stored.ciphertext(), stored.nonce(), stored.keyId()));
        } catch (IllegalStateException e) {
            throw new IllegalStateException("Could not decrypt a refresh token for character " + eveCharacterId);
        }
    }
}
