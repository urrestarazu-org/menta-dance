package com.menta.auth.infrastructure.config;

import com.menta.auth.application.port.in.ActivateAccountUseCase;
import com.menta.auth.application.port.in.AdminPasswordResetUseCase;
import com.menta.auth.application.port.in.ChangeUserRoleUseCase;
import com.menta.auth.application.port.in.CreateUserUseCase;
import com.menta.auth.application.port.in.GetAdminUserDetailUseCase;
import com.menta.auth.application.port.in.GetCurrentUserUseCase;
import com.menta.auth.application.port.in.ListUsersUseCase;
import com.menta.auth.application.port.in.LoginUseCase;
import com.menta.auth.application.port.in.LogoutUseCase;
import com.menta.auth.application.port.in.RefreshTokenUseCase;
import com.menta.auth.application.port.in.RegisterUserUseCase;
import com.menta.auth.application.port.in.RequestPasswordResetUseCase;
import com.menta.auth.application.port.in.ResendActivationUseCase;
import com.menta.auth.application.port.in.ResetPasswordUseCase;
import com.menta.auth.application.port.in.ResolveUserDisplayNamesUseCase;
import com.menta.auth.application.port.in.UpdateUserProfileUseCase;
import com.menta.auth.application.port.in.ValidateActivationTokenUseCase;
import com.menta.auth.application.port.out.AccessTokenIssuer;
import com.menta.auth.application.port.out.AccountTokenLinkBuilder;
import com.menta.auth.application.port.out.ActivationDeliveryCipher;
import com.menta.auth.application.port.out.ActivationRateLimitPort;
import com.menta.auth.application.port.out.ActivationTokenGenerator;
import com.menta.auth.application.port.out.ActivationTokenHasher;
import com.menta.auth.application.port.out.ActivationTokenRepository;
import com.menta.auth.application.port.out.AuthDegradedGuard;
import com.menta.auth.application.port.out.Clock;
import com.menta.auth.application.port.out.LoginAttemptAuditPort;
import com.menta.auth.application.port.out.LoginRateLimitPort;
import com.menta.auth.application.port.out.OutboxAppender;
import com.menta.auth.application.port.out.PasswordEncoderPort;
import com.menta.auth.application.port.out.PasswordResetAttemptRateLimitPort;
import com.menta.auth.application.port.out.PasswordResetDeliveryCipher;
import com.menta.auth.application.port.out.PasswordResetRequestRateLimitPort;
import com.menta.auth.application.port.out.PasswordResetTokenGenerator;
import com.menta.auth.application.port.out.PasswordResetTokenHasher;
import com.menta.auth.application.port.out.PasswordResetTokenRepository;
import com.menta.auth.application.port.out.RefreshTokenRepository;
import com.menta.auth.application.port.out.TokenBlacklistPort;
import com.menta.auth.application.port.out.TokenHasher;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.application.usecase.ActivateAccountUseCaseImpl;
import com.menta.auth.application.usecase.ActivationTokenIssuer;
import com.menta.auth.application.usecase.AdminPasswordResetUseCaseImpl;
import com.menta.auth.application.usecase.ChangeUserRoleUseCaseImpl;
import com.menta.auth.application.usecase.CreateUserUseCaseImpl;
import com.menta.auth.application.usecase.GetAdminUserDetailUseCaseImpl;
import com.menta.auth.application.usecase.GetCurrentUserUseCaseImpl;
import com.menta.auth.application.usecase.ListUsersUseCaseImpl;
import com.menta.auth.application.usecase.LoginUseCaseImpl;
import com.menta.auth.application.usecase.LogoutUseCaseImpl;
import com.menta.auth.application.usecase.PasswordResetTokenIssuer;
import com.menta.auth.application.usecase.RefreshTokenUseCaseImpl;
import com.menta.auth.application.usecase.RegisterUserUseCaseImpl;
import com.menta.auth.application.usecase.RequestPasswordResetUseCaseImpl;
import com.menta.auth.application.usecase.ResendActivationUseCaseImpl;
import com.menta.auth.application.usecase.ResetPasswordUseCaseImpl;
import com.menta.auth.application.usecase.ResolveUserDisplayNamesUseCaseImpl;
import com.menta.auth.application.usecase.UpdateUserProfileUseCaseImpl;
import com.menta.auth.application.usecase.ValidateActivationTokenUseCaseImpl;
import com.menta.auth.domain.repository.UserRepository;
import com.menta.auth.infrastructure.activation.AesGcmActivationDeliveryCipher;
import com.menta.auth.infrastructure.activation.RedisActivationRateLimitPort;
import com.menta.auth.infrastructure.activation.SecureRandomActivationTokenGenerator;
import com.menta.auth.infrastructure.activation.Sha256ActivationTokenHasher;
import com.menta.auth.infrastructure.passwordreset.AesGcmPasswordResetDeliveryCipher;
import com.menta.auth.infrastructure.passwordreset.RedisPasswordResetAttemptRateLimitPort;
import com.menta.auth.infrastructure.passwordreset.RedisPasswordResetRequestRateLimitPort;
import com.menta.auth.infrastructure.passwordreset.SecureRandomPasswordResetTokenGenerator;
import com.menta.auth.infrastructure.passwordreset.Sha256PasswordResetTokenHasher;
import com.menta.auth.infrastructure.security.JwtService;
import com.menta.auth.infrastructure.security.LoggingLoginAttemptAuditPort;
import com.menta.auth.infrastructure.security.RedisLoginRateLimitPort;
import com.menta.auth.infrastructure.security.Sha256TokenHasher;
import com.menta.auth.infrastructure.security.TokenBlacklistPortImpl;
import com.menta.auth.infrastructure.transaction.TransactionalActivateAccountUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalAdminPasswordResetUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalChangeUserRoleUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalCreateUserUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalGetAdminUserDetailUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalLoginUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalLogoutUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalRefreshTokenUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalRegisterUserUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalRequestPasswordResetUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalResendActivationUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalResetPasswordUseCase;
import com.menta.auth.infrastructure.transaction.TransactionalUpdateUserProfileUseCase;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Wires the application use cases and the JWT issuer bean. Adapter classes
 * (UserRepositoryAdapter, RefreshTokenRepositoryAdapter, TokenBlacklistPortImpl,
 * OutboxJpaAppender, Sha256TokenHasher, PasswordEncoderAdapter) are
 * {@code @Component}-scanned.
 *
 * <p>The {@code @Bean}-methods here exist for two reasons:
 *   1. Constructor injection: JwtService needs the resolved base64 secret +
 *      TTL at construction; Spring cannot satisfy that with @Autowired
 *      alone. The {@code @Value} placeholders ({@code auth.jwt.base64-secret},
 *      {@code auth.access-token-ttl-seconds}) tie the secret to application.yml.
 *   2. Composition: each use case is a plain Java class; this config is
 *      where they are wired to their port dependencies. Calling the use cases
 *      directly from controllers keeps the wiring explicit and traceable
 *      (no implicit {@code @Autowired} on use-case classes — the orchestrator
 *      wants ports visible at the boundary).
 *
 * <p>The TokenBlacklistPortImpl is bound to BOTH {@link TokenBlacklistPort} and
 * {@link AuthDegradedGuard} (it implements both). The latter is what the
 * login/refresh/logout use cases consult for the fail-closed 503 path.
 */
@Configuration
public class AuthConfiguration {

    /**
     * Dev-only default secret. Used to detect insecure configuration in production.
     */
    private static final String DEV_DEFAULT_SECRET =
        "ZGV2LW9ubHktc2VjcmV0LXdpdGgtMzItYnl0ZXMtbWluaW11bS0zMmJ5dGVzLW1pbmltdW0tMzJieXRlcw==";
    private static final String DEV_DEFAULT_ACTIVATION_DELIVERY_KEY =
        "YWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWE=";
    /**
     * Distinct from the activation default on purpose: the two flows use
     * independent keys so rotating or compromising one never affects the
     * other. A shared default would quietly re-couple them in every
     * environment that forgets to override.
     */
    private static final String DEV_DEFAULT_PASSWORD_RESET_DELIVERY_KEY =
        "YmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmI=";

    /**
     * Profiles considered production environments where dev secrets are forbidden.
     */
    private static final Set<String> PRODUCTION_PROFILES = Set.of("prod", "production", "staging");

    private final Environment environment;

    public AuthConfiguration(Environment environment) {
        this.environment = environment;
    }

    /**
     * Base64-encoded HS256 secret. The auth secret MUST be at least 32 bytes
     * (256 bits) raw — JwtService validates this at construction. The dev-only
     * default below is a 32-byte padding-string; production MUST inject a
     * strong value via application.yml / env (.env never committed).
     */
    @Value("${auth.jwt.base64-secret:" + DEV_DEFAULT_SECRET + "}")
    private String jwtBase64Secret;

    @Value("${auth.access-token-ttl-seconds:900}")
    private long accessTokenTtlSeconds;

    /**
     * TTL for a freshly-issued activation token (design.md decision #3:
     * 24h default, configurable). ISO-8601 duration string; Spring binds
     * {@code java.time.Duration} @Value placeholders natively.
     */
    @Value("${auth.activation.token-ttl:PT24H}")
    private Duration activationTokenTtl;

    @Value("${auth.activation.delivery-key:" + DEV_DEFAULT_ACTIVATION_DELIVERY_KEY + "}")
    private String activationDeliveryKey;

    @Value("${auth.activation.delivery-key-version:1}")
    private int activationDeliveryKeyVersion;

    /** TTL for a freshly-issued password-reset token (US-AUTH-005: 1 hour). */
    @Value("${auth.password-reset.token-ttl:PT1H}")
    private Duration passwordResetTokenTtl;

    @Value("${auth.password-reset.delivery-key:" + DEV_DEFAULT_PASSWORD_RESET_DELIVERY_KEY + "}")
    private String passwordResetDeliveryKey;

    @Value("${auth.password-reset.delivery-key-version:1}")
    private int passwordResetDeliveryKeyVersion;

    /**
     * Fail-fast validation: reject dev-only secret in production profiles.
     * This prevents accidental deployment with insecure defaults.
     */
    @PostConstruct
    void validateSecretNotDefaultInProduction() {
        if (isProductionProfile() && (DEV_DEFAULT_SECRET.equals(jwtBase64Secret)
            || DEV_DEFAULT_ACTIVATION_DELIVERY_KEY.equals(activationDeliveryKey)
            || DEV_DEFAULT_PASSWORD_RESET_DELIVERY_KEY.equals(passwordResetDeliveryKey))) {
            throw new IllegalStateException(
                "SECURITY: production requires non-default JWT, activation delivery and "
                    + "password reset delivery keys. "
                    + "Set them via environment variables. Active profiles: "
                    + String.join(", ", environment.getActiveProfiles())
            );
        }
    }

    private boolean isProductionProfile() {
        for (String profile : environment.getActiveProfiles()) {
            if (PRODUCTION_PROFILES.contains(profile.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public TokenHasher tokenHasher() {
        return new Sha256TokenHasher();
    }

    @Bean
    public AccessTokenIssuer accessTokenIssuer(Clock clock) {
        return new JwtService(jwtBase64Secret, Duration.ofSeconds(accessTokenTtlSeconds), clock);
    }

    /**
     * PR2 (tasks 2.1/2.2/2.3/2.4) replaces every placeholder bean below with a
     * real JPA/Redis/AES-GCM adapter. Exposed individually so the upcoming
     * {@code ActivateAccountUseCase}/{@code ResendActivationUseCase} beans
     * (task 1.6) can reuse the same instances.
     */
    @Bean
    public ActivationTokenGenerator activationTokenGenerator() {
        return new SecureRandomActivationTokenGenerator();
    }

    @Bean
    public ActivationTokenHasher activationTokenHasher() {
        return new Sha256ActivationTokenHasher();
    }

    @Bean
    public ActivationDeliveryCipher activationDeliveryCipher() {
        return new AesGcmActivationDeliveryCipher(
            activationDeliveryKey, activationDeliveryKeyVersion
        );
    }

    @Bean
    public ActivationRateLimitPort activationRateLimitPort(
        org.springframework.data.redis.core.RedisTemplate<String, String> redisTemplate,
        @Value("${auth.activation.rate-limit.email-max-attempts:3}") long emailMaxAttempts,
        @Value("${auth.activation.rate-limit.client-max-attempts:10}") long clientMaxAttempts,
        @Value("${auth.activation.rate-limit.window-seconds:900}") long windowSeconds
    ) {
        return new RedisActivationRateLimitPort(
            redisTemplate, emailMaxAttempts, clientMaxAttempts, Duration.ofSeconds(windowSeconds)
        );
    }

    /**
     * The shared generate/hash/encrypt/persist/outbox sequence behind every activation email: registration,
     * resend and account creation by an administrator.
     */
    @Bean
    public ActivationTokenIssuer activationTokenIssuer(
        ActivationTokenRepository activationTokenRepository,
        ActivationTokenGenerator activationTokenGenerator,
        ActivationTokenHasher activationTokenHasher,
        ActivationDeliveryCipher activationDeliveryCipher,
        OutboxAppender outboxAppender
    ) {
        return new ActivationTokenIssuer(
            activationTokenRepository,
            activationTokenGenerator,
            activationTokenHasher,
            activationDeliveryCipher,
            outboxAppender,
            activationTokenTtl
        );
    }

    @Bean
    public RegisterUserUseCase registerUserUseCase(
        UserRepository userRepository,
        PasswordEncoderPort passwordEncoder,
        ActivationRateLimitPort activationRateLimitPort,
        ActivationTokenIssuer activationTokenIssuer,
        Clock clock
    ) {
        RegisterUserUseCaseImpl implementation = new RegisterUserUseCaseImpl(
            userRepository, passwordEncoder, activationRateLimitPort, activationTokenIssuer, clock
        );
        return new TransactionalRegisterUserUseCase(implementation);
    }

    @Bean
    public ActivateAccountUseCase activateAccountUseCase(
        ActivationTokenRepository activationTokenRepository,
        ActivationTokenHasher activationTokenHasher,
        UserRepository userRepository,
        PasswordEncoderPort passwordEncoder,
        Clock clock
    ) {
        return new TransactionalActivateAccountUseCase(new ActivateAccountUseCaseImpl(
            activationTokenRepository, activationTokenHasher, userRepository, passwordEncoder, clock
        ));
    }

    @Bean
    public ValidateActivationTokenUseCase validateActivationTokenUseCase(
        ActivationTokenRepository activationTokenRepository,
        ActivationTokenHasher activationTokenHasher,
        UserRepository userRepository,
        Clock clock
    ) {
        return new ValidateActivationTokenUseCaseImpl(
            activationTokenRepository, activationTokenHasher, userRepository, clock
        );
    }

    @Bean
    public ResendActivationUseCase resendActivationUseCase(
        UserRepository userRepository,
        ActivationTokenRepository activationTokenRepository,
        ActivationRateLimitPort activationRateLimitPort,
        ActivationTokenIssuer activationTokenIssuer,
        Clock clock
    ) {
        ResendActivationUseCaseImpl implementation = new ResendActivationUseCaseImpl(
            userRepository, activationTokenRepository, activationRateLimitPort, activationTokenIssuer, clock
        );
        return new TransactionalResendActivationUseCase(implementation);
    }

    // -- Password reset (US-AUTH-005 / US-AUTH-006) -------------------------

    @Bean
    public PasswordResetTokenGenerator passwordResetTokenGenerator() {
        return new SecureRandomPasswordResetTokenGenerator();
    }

    @Bean
    public PasswordResetTokenHasher passwordResetTokenHasher() {
        return new Sha256PasswordResetTokenHasher();
    }

    /**
     * Its own AES-GCM key, independent from {@link #activationDeliveryCipher}:
     * rotating or compromising one delivery key must never take the other
     * flow down with it.
     */
    @Bean
    public PasswordResetDeliveryCipher passwordResetDeliveryCipher() {
        return new AesGcmPasswordResetDeliveryCipher(
            passwordResetDeliveryKey, passwordResetDeliveryKeyVersion
        );
    }

    /** US-AUTH-005: 3 solicitudes/hora por email, 10/hora por IP. */
    @Bean
    public PasswordResetRequestRateLimitPort passwordResetRequestRateLimitPort(
        org.springframework.data.redis.core.RedisTemplate<String, String> redisTemplate,
        @Value("${auth.password-reset.request-rate-limit.email-max-attempts:3}") long emailMax,
        @Value("${auth.password-reset.request-rate-limit.client-max-attempts:10}") long clientMax,
        @Value("${auth.password-reset.request-rate-limit.window-seconds:3600}") long windowSeconds
    ) {
        return new RedisPasswordResetRequestRateLimitPort(
            redisTemplate, emailMax, clientMax, Duration.ofSeconds(windowSeconds)
        );
    }

    /** US-AUTH-006: 10 intentos/hora por IP. */
    @Bean
    public PasswordResetAttemptRateLimitPort passwordResetAttemptRateLimitPort(
        org.springframework.data.redis.core.RedisTemplate<String, String> redisTemplate,
        @Value("${auth.password-reset.attempt-rate-limit.client-max-attempts:10}") long clientMax,
        @Value("${auth.password-reset.attempt-rate-limit.window-seconds:3600}") long windowSeconds
    ) {
        return new RedisPasswordResetAttemptRateLimitPort(
            redisTemplate, clientMax, Duration.ofSeconds(windowSeconds)
        );
    }

    @Bean
    public RequestPasswordResetUseCase requestPasswordResetUseCase(
        UserRepository userRepository,
        PasswordResetTokenRepository passwordResetTokenRepository,
        PasswordResetTokenGenerator passwordResetTokenGenerator,
        PasswordResetTokenHasher passwordResetTokenHasher,
        PasswordResetDeliveryCipher passwordResetDeliveryCipher,
        PasswordResetRequestRateLimitPort passwordResetRequestRateLimitPort,
        OutboxAppender outboxAppender,
        Clock clock
    ) {
        RequestPasswordResetUseCaseImpl implementation = new RequestPasswordResetUseCaseImpl(
            userRepository,
            passwordResetTokenRepository,
            passwordResetTokenGenerator,
            passwordResetTokenHasher,
            passwordResetDeliveryCipher,
            passwordResetRequestRateLimitPort,
            outboxAppender,
            clock,
            passwordResetTokenTtl
        );
        return new TransactionalRequestPasswordResetUseCase(implementation);
    }

    @Bean
    public ResetPasswordUseCase resetPasswordUseCase(
        PasswordResetTokenRepository passwordResetTokenRepository,
        PasswordResetTokenHasher passwordResetTokenHasher,
        PasswordResetAttemptRateLimitPort passwordResetAttemptRateLimitPort,
        UserRepository userRepository,
        PasswordEncoderPort passwordEncoder,
        RefreshTokenRepository refreshTokenRepository,
        LoginRateLimitPort loginRateLimitPort,
        Clock clock,
        OutboxAppender outboxAppender
    ) {
        ResetPasswordUseCaseImpl implementation = new ResetPasswordUseCaseImpl(
            passwordResetTokenRepository,
            passwordResetTokenHasher,
            passwordResetAttemptRateLimitPort,
            userRepository,
            passwordEncoder,
            refreshTokenRepository,
            loginRateLimitPort,
            clock,
            outboxAppender
        );
        return new TransactionalResetPasswordUseCase(implementation);
    }

    /**
     * Separate key namespace and budget from {@link #activationRateLimitPort}:
     * burning activation attempts must never cost a user their ability to log
     * in. These budgets count FAILURES only (ADR-0035); the volumetric ceiling
     * lives in NGINX.
     */
    @Bean
    public LoginRateLimitPort loginRateLimitPort(
        org.springframework.data.redis.core.RedisTemplate<String, String> redisTemplate,
        @Value("${auth.login.rate-limit.email-max-failures:10}") long emailMaxFailures,
        @Value("${auth.login.rate-limit.client-max-failures:50}") long clientMaxFailures,
        @Value("${auth.login.rate-limit.window-seconds:900}") long windowSeconds
    ) {
        return new RedisLoginRateLimitPort(
            redisTemplate, emailMaxFailures, clientMaxFailures, Duration.ofSeconds(windowSeconds)
        );
    }

    @Bean
    public LoginAttemptAuditPort loginAttemptAuditPort() {
        return new LoggingLoginAttemptAuditPort();
    }

    @Bean
    public LoginUseCase loginUseCase(
        UserRepository userRepository,
        PasswordEncoderPort passwordEncoder,
        AccessTokenIssuer accessTokenIssuer,
        TokenHasher tokenHasher,
        RefreshTokenRepository refreshTokenRepository,
        AuthDegradedGuard authDegradedGuard,
        LoginRateLimitPort loginRateLimitPort,
        LoginAttemptAuditPort loginAttemptAuditPort,
        Clock clock
    ) {
        LoginUseCaseImpl implementation = new LoginUseCaseImpl(
            userRepository,
            passwordEncoder,
            accessTokenIssuer,
            tokenHasher,
            refreshTokenRepository,
            authDegradedGuard,
            loginRateLimitPort,
            loginAttemptAuditPort,
            clock
        );
        return new TransactionalLoginUseCase(implementation);
    }

    @Bean
    public RefreshTokenUseCase refreshTokenUseCase(
        UserRepository userRepository,
        RefreshTokenRepository refreshTokenRepository,
        AccessTokenIssuer accessTokenIssuer,
        TokenHasher tokenHasher,
        OutboxAppender outboxAppender,
        AuthDegradedGuard authDegradedGuard,
        Clock clock
    ) {
        RefreshTokenUseCaseImpl implementation = new RefreshTokenUseCaseImpl(
            userRepository,
            refreshTokenRepository,
            accessTokenIssuer,
            tokenHasher,
            outboxAppender,
            authDegradedGuard,
            clock
        );
        return new TransactionalRefreshTokenUseCase(implementation);
    }

    @Bean
    public LogoutUseCase logoutUseCase(
        UserRepository userRepository,
        RefreshTokenRepository refreshTokenRepository,
        TokenHasher tokenHasher,
        OutboxAppender outboxAppender,
        AuthDegradedGuard authDegradedGuard,
        Clock clock
    ) {
        LogoutUseCaseImpl implementation = new LogoutUseCaseImpl(
            userRepository,
            refreshTokenRepository,
            tokenHasher,
            outboxAppender,
            authDegradedGuard,
            clock
        );
        return new TransactionalLogoutUseCase(implementation);
    }

    // -- Administration of users (#378) --------------------------------------

    @Bean
    public ListUsersUseCase listUsersUseCase(UserAdminRepository userAdminRepository) {
        return new ListUsersUseCaseImpl(userAdminRepository);
    }

    /** #749: the authenticated user's own account; read-only, no transaction. */
    @Bean
    public GetCurrentUserUseCase getCurrentUserUseCase(UserRepository userRepository) {
        return new GetCurrentUserUseCaseImpl(userRepository);
    }

    /** #355: how the staff-facing roster of a physical session names its students; read-only, no transaction. */
    @Bean
    public ResolveUserDisplayNamesUseCase resolveUserDisplayNamesUseCase(UserAdminRepository userAdminRepository) {
        return new ResolveUserDisplayNamesUseCaseImpl(userAdminRepository);
    }

    @Bean
    public CreateUserUseCase createUserUseCase(
        UserRepository userRepository,
        PasswordEncoderPort passwordEncoder,
        ActivationTokenIssuer activationTokenIssuer,
        UserAuditRepository userAuditRepository,
        Clock clock
    ) {
        CreateUserUseCaseImpl implementation = new CreateUserUseCaseImpl(
            userRepository, passwordEncoder, activationTokenIssuer, userAuditRepository, clock
        );
        return new TransactionalCreateUserUseCase(implementation);
    }

    @Bean
    public ChangeUserRoleUseCase changeUserRoleUseCase(
        UserAdminRepository userAdminRepository,
        UserRepository userRepository,
        RefreshTokenRepository refreshTokenRepository,
        OutboxAppender outboxAppender,
        UserAuditRepository userAuditRepository,
        Clock clock
    ) {
        ChangeUserRoleUseCaseImpl implementation = new ChangeUserRoleUseCaseImpl(
            userAdminRepository,
            userRepository,
            refreshTokenRepository,
            outboxAppender,
            userAuditRepository,
            clock
        );
        return new TransactionalChangeUserRoleUseCase(implementation);
    }

    /**
     * #917: an administrator changes the first and last name of a user; the update and its audit entry share one
     * transaction.
     */
    @Bean
    public UpdateUserProfileUseCase updateUserProfileUseCase(
        UserAdminRepository userAdminRepository,
        UserRepository userRepository,
        UserAuditRepository userAuditRepository,
        Clock clock
    ) {
        return new TransactionalUpdateUserProfileUseCase(
            new UpdateUserProfileUseCaseImpl(userAdminRepository, userRepository, userAuditRepository, clock)
        );
    }

    /**
     * #911: the generate/hash/persist sequence of password-reset tokens, with the same TTL as the self-service
     * flow ({@code auth.password-reset.token-ttl}). {@link RequestPasswordResetUseCaseImpl} builds its own from
     * the same ports.
     */
    @Bean
    public PasswordResetTokenIssuer passwordResetTokenIssuer(
        PasswordResetTokenRepository passwordResetTokenRepository,
        PasswordResetTokenGenerator passwordResetTokenGenerator,
        PasswordResetTokenHasher passwordResetTokenHasher,
        PasswordResetDeliveryCipher passwordResetDeliveryCipher,
        OutboxAppender outboxAppender
    ) {
        return new PasswordResetTokenIssuer(
            passwordResetTokenRepository,
            passwordResetTokenGenerator,
            passwordResetTokenHasher,
            passwordResetDeliveryCipher,
            outboxAppender,
            passwordResetTokenTtl
        );
    }

    /**
     * #911: an administrator lets a user choose their own password, by email or with a single-use link. No rate
     * limiter and no new property: the route is ADMIN only and every issue is audited.
     */
    @Bean
    public AdminPasswordResetUseCase adminPasswordResetUseCase(
        UserAdminRepository userAdminRepository,
        PasswordResetTokenRepository passwordResetTokenRepository,
        ActivationTokenRepository activationTokenRepository,
        PasswordResetTokenIssuer passwordResetTokenIssuer,
        ActivationTokenIssuer activationTokenIssuer,
        AccountTokenLinkBuilder accountTokenLinkBuilder,
        UserAuditRepository userAuditRepository,
        Clock clock
    ) {
        AdminPasswordResetUseCaseImpl implementation = new AdminPasswordResetUseCaseImpl(
            userAdminRepository,
            passwordResetTokenRepository,
            activationTokenRepository,
            passwordResetTokenIssuer,
            activationTokenIssuer,
            accountTokenLinkBuilder,
            userAuditRepository,
            clock
        );
        return new TransactionalAdminPasswordResetUseCase(implementation);
    }

    /** #911: one account and its latest changes for the administrator's detail page; read-only transaction. */
    @Bean
    public GetAdminUserDetailUseCase getAdminUserDetailUseCase(
        UserRepository userRepository,
        UserAuditRepository userAuditRepository,
        UserAdminRepository userAdminRepository
    ) {
        return new TransactionalGetAdminUserDetailUseCase(
            new GetAdminUserDetailUseCaseImpl(userRepository, userAuditRepository, userAdminRepository)
        );
    }

    /**
     * Both ports are satisfied by the single TokenBlacklistPortImpl bean — no
     * need for a second instance. Kept here as documentation of the deliberate
     * wiring; the bean itself is @Component-scanned.
     */
    @SuppressWarnings("unused")
    private static final Class<?> DUAL_PORT_IMPL = TokenBlacklistPortImpl.class;
}
