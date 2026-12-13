package com.eveassist.secrets.internal;

import com.eveassist.secrets.SealedSecret;
import com.eveassist.secrets.SecretCipher;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import org.springframework.stereotype.Component;

/** AES-256-GCM with a random 96-bit nonce per secret. The context and key id are the associated data. */
@Component
final class AesGcmSecretCipher implements SecretCipher {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final DataKeyProvider keys;
    private final SecureRandom random = new SecureRandom();

    AesGcmSecretCipher(DataKeyProvider keys) {
        this.keys = keys;
    }

    @Override
    public SealedSecret encrypt(String context, String secret) {
        var keyId = keys.keyId();
        var nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.key(keyId), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(associatedData(context, keyId));
            return new SealedSecret(cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8)), nonce, keyId);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt a secret");
        }
    }

    @Override
    public String decrypt(String context, SealedSecret stored) {
        try {
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keys.key(stored.keyId()), new GCMParameterSpec(TAG_BITS, stored.nonce()));
            cipher.updateAAD(associatedData(context, stored.keyId()));
            return new String(cipher.doFinal(stored.ciphertext()), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not decrypt a secret");
        }
    }

    private static byte[] associatedData(String context, String keyId) {
        return (context + ":" + keyId).getBytes(StandardCharsets.UTF_8);
    }
}
