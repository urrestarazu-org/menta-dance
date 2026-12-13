package com.menta.auth.infrastructure.link;

import com.menta.auth.application.port.out.AccountTokenLinkBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Builds the token links from the same properties, defaults and normalization ({@link TokenLinks}) as the mail
 * adapters ({@code SpringMailPasswordResetNotificationAdapter}, {@code SpringMailActivationNotificationAdapter}),
 * so a link handed over by an administrator is the very link the email would carry.
 *
 * <p>The raw token is a credential: nothing here logs it, and no exception message carries it.
 */
@Component
public class ConfiguredAccountTokenLinkBuilder implements AccountTokenLinkBuilder {

    private final String passwordResetPrefix;
    private final String activationPrefix;

    public ConfiguredAccountTokenLinkBuilder(
        @Value("${auth.password-reset.public-base-url:http://localhost:8080}") String passwordResetBaseUrl,
        @Value("${auth.password-reset.link-path:/restablecer-contrasena/}") String passwordResetLinkPath,
        @Value("${auth.activation.public-base-url:http://localhost:8080}") String activationBaseUrl,
        @Value("${auth.activation.link-path:/activar/}") String activationLinkPath
    ) {
        this.passwordResetPrefix = TokenLinks.baseUrl(passwordResetBaseUrl, "password reset public base URL")
            + TokenLinks.linkPath(passwordResetLinkPath, "password reset link path");
        this.activationPrefix = TokenLinks.baseUrl(activationBaseUrl, "activation public base URL")
            + TokenLinks.linkPath(activationLinkPath, "activation link path");
    }

    @Override
    public String passwordResetLink(String rawToken) {
        return passwordResetPrefix + TokenLinks.requiredValue(rawToken, "raw token");
    }

    @Override
    public String activationLink(String rawToken) {
        return activationPrefix + TokenLinks.requiredValue(rawToken, "raw token");
    }
}
