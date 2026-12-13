package com.eveassist.characters.internal.linking;

import com.eveassist.characters.internal.sso.EveSsoProperties;
import com.eveassist.characters.internal.tokens.TokenCipher;
import com.eveassist.secrets.SecretCipher;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(EveSsoProperties.class)
class CharactersConfig {

    @Bean
    TokenCipher tokenCipher(SecretCipher cipher) {
        return new TokenCipher(cipher);
    }
}
