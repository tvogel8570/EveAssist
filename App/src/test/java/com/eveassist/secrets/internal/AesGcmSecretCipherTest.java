package com.eveassist.secrets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.secrets.SealedSecret;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class AesGcmSecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    private final AesGcmSecretCipher cipher = new AesGcmSecretCipher(new EnvDataKeyProvider(KEY));

    @Test
    void decryptsWhatItEncrypted() {
        var stored = cipher.encrypt("90000001", "refresh-token-value");

        assertThat(cipher.decrypt("90000001", stored)).isEqualTo("refresh-token-value");
        assertThat(stored.keyId()).isEqualTo(EnvDataKeyProvider.KEY_ID);
        assertThat(new String(stored.ciphertext())).doesNotContain("refresh-token-value");
    }

    @Test
    void usesANewNonceEachTime() {
        var first = cipher.encrypt("90000001", "same");
        var second = cipher.encrypt("90000001", "same");

        assertThat(first.nonce()).hasSize(12).isNotEqualTo(second.nonce());
        assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());
    }

    @Test
    void aCiphertextCopiedToAnotherCharacterDoesNotDecrypt() {
        var stored = cipher.encrypt("90000001", "secret-token");

        assertThatThrownBy(() -> cipher.decrypt("90000002", stored))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("secret-token");
    }

    @Test
    void aTamperedCiphertextDoesNotDecrypt() {
        var stored = cipher.encrypt("90000001", "secret-token");
        var tampered = Arrays.copyOf(stored.ciphertext(), stored.ciphertext().length);
        tampered[0] ^= 1;

        assertThatThrownBy(() -> cipher.decrypt("90000001", new SealedSecret(tampered, stored.nonce(), stored.keyId())))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesAKeyOfTheWrongLength() {
        assertThatThrownBy(() -> new EnvDataKeyProvider(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    /** Written by the cipher as it was before it moved here: stored refresh tokens must still decrypt. */
    @Test
    void decryptsARefreshTokenStoredBeforeTheCipherMoved() {
        var devKey = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
        var stored = new SealedSecret(Base64.getDecoder().decode("0gHU+zXQd1D/JLNZGagN7hCpHgYugEgq/qkgCERTIgAttaIOp3o="),
                Base64.getDecoder().decode("/cWzjJ8FnE5nYGg+"), "env-1");

        assertThat(new AesGcmSecretCipher(new EnvDataKeyProvider(devKey)).decrypt("90000001", stored))
                .isEqualTo("stored-before-the-move");
    }
}
