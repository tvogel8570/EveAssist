package com.eveassist.secrets.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.services.kms.KmsClient;

/**
 * The property names keep their {@code eveassist.characters} prefix from when only refresh tokens were encrypted, so
 * that no environment has to change.
 */
@Configuration
class SecretsConfig {

    @Bean
    DataKeyProvider dataKeyProvider(Environment environment,
            @Value("${eveassist.characters.token-data-key:}") String envKey,
            @Value("${eveassist.characters.token-data-key-wrapped:}") String wrappedKey,
            @Value("${eveassist.characters.kms-key-id:}") String kmsKeyId) {
        return DataKeyProviders.choose(envKey, wrappedKey, kmsKeyId, environment.acceptsProfiles(Profiles.of("prod")),
                // credentials from the instance role, the region from AWS_REGION
                () -> KmsClient.builder().httpClient(UrlConnectionHttpClient.create()).build());
    }
}
