package com.eveassist.characters.internal.linking;

import com.eveassist.characters.CharacterScopeSource;
import com.eveassist.characters.Feature;
import java.util.List;
import java.util.UUID;
import com.eveassist.characters.internal.sso.EveSso;
import com.eveassist.characters.internal.tokens.CharacterAccessTokens;
import com.eveassist.characters.internal.tokens.TokenCipher;
import com.eveassist.identity.Viewer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Links a character through EVE SSO, in the request that needs it (see identity-and-tokens.md, First build). The
 * caller keeps the {@code state} this hands out in the session and gives it back with the callback.
 */
@Service
public class CharacterLinking {

    public enum Result { LINKED, RENEWED, ON_ANOTHER_ACCOUNT, STATE_MISMATCH, REFUSED, NO_FEATURE_ON }

    /** Where to send the browser, and the state to keep until it comes back. */
    public record Start(String authorizeUrl, String state) {
    }

    private static final Logger log = LoggerFactory.getLogger(CharacterLinking.class);

    private static String abbreviate(String text) {
        return text == null || text.length() <= 300 ? text : text.substring(0, 300) + "...";
    }

    private final EveSso sso;
    private final FeatureRepository features;
    private final CharacterRepository characters;
    private final List<CharacterScopeSource> extraScopes;
    private final TokenCipher cipher;
    private final PortraitSource portraits;
    private final CharacterAccessTokens accessTokens;
    private final SecureRandom random = new SecureRandom();

    CharacterLinking(EveSso sso, FeatureRepository features, CharacterRepository characters, TokenCipher cipher,
            PortraitSource portraits, CharacterAccessTokens accessTokens, List<CharacterScopeSource> extraScopes) {
        this.extraScopes = extraScopes;
        this.accessTokens = accessTokens;
        this.sso = sso;
        this.features = features;
        this.characters = characters;
        this.cipher = cipher;
        this.portraits = portraits;
    }

    /**
     * Asks for the scopes of the turned-on features, and for a character named by {@code characterId} also for those
     * chosen for that character alone. Nothing else is asked for. Empty when that is nothing. A character of another
     * account adds nothing.
     */
    public Optional<Start> start(Viewer viewer, UUID characterId) {
        Set<String> scopes = new TreeSet<>();
        features.turnedOn(viewer.accountId()).forEach(feature -> scopes.addAll(feature.scopes()));
        if (characterId != null && characters.findOwnedEveId(viewer.accountId(), characterId).isPresent()) {
            extraScopes.forEach(source -> scopes.addAll(source.extraScopes(characterId)));
        }
        if (scopes.isEmpty()) {
            return Optional.empty();
        }
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return Optional.of(new Start(sso.authorizeUrl(state, scopes), state));
    }

    public Result complete(Viewer viewer, String expectedState, String state, String code) {
        if (expectedState == null || state == null
                || !MessageDigest.isEqual(expectedState.getBytes(StandardCharsets.UTF_8),
                        state.getBytes(StandardCharsets.UTF_8))) {
            return Result.STATE_MISMATCH;
        }
        EveSso.SsoLink link;
        try {
            link = sso.exchange(code);
        } catch (EveSso.SsoException e) {
            // the message and the cause's type and message say what failed, and never hold a token
            var cause = e.getCause();
            log.warn("Linking was refused: {}{}", e.getMessage(), cause == null ? ""
                    : " (" + cause.getClass().getSimpleName() + ": " + abbreviate(cause.getMessage()) + ")");
            return Result.REFUSED;
        }
        var identity = link.identity();
        var outcome = characters.link(viewer.accountId(), identity.characterId(), identity.name(),
                identity.ownerHash(), identity.scopes(), cipher.encrypt(identity.characterId(), link.refreshToken()));
        if (outcome != CharacterRepository.LinkOutcome.ON_ANOTHER_ACCOUNT) {
            // the scopes and the token are new, so a cached access token must not be used
            accessTokens.forget(identity.characterId());
        }
        // The previous refresh token is deliberately not revoked here. Revoking it at EVE also ended the new one:
        // five characters linked again while their old tokens were still valid were refused at their first refresh
        // (seen 2026-11-10), and only characters whose old token was already dead kept a working new one. See
        // identity-and-tokens.md, Revocation.
        if (outcome != CharacterRepository.LinkOutcome.ON_ANOTHER_ACCOUNT) {
            portraits.fetch(identity.characterId())
                    .ifPresent(portrait -> characters.storePortrait(identity.characterId(), portrait));
        }
        return switch (outcome) {
            case LINKED -> Result.LINKED;
            case RENEWED -> Result.RENEWED;
            case ON_ANOTHER_ACCOUNT -> Result.ON_ANOTHER_ACCOUNT;
        };
    }

    public Set<Feature> featuresOn(Viewer viewer) {
        return features.turnedOn(viewer.accountId());
    }
}
