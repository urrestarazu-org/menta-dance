package com.menta.auth.application.usecase;

import com.menta.auth.application.dto.RequestPasswordResetCommand;
import com.menta.auth.application.dto.RequestPasswordResetResult;
import com.menta.auth.application.port.in.RequestPasswordResetUseCase;
import com.menta.auth.application.port.out.Clock;
import com.menta.auth.application.port.out.OutboxAppender;
import com.menta.auth.application.port.out.PasswordResetDeliveryCipher;
import com.menta.auth.application.port.out.PasswordResetRequestRateLimitPort;
import com.menta.auth.application.port.out.PasswordResetTokenGenerator;
import com.menta.auth.application.port.out.PasswordResetTokenHasher;
import com.menta.auth.application.port.out.PasswordResetTokenRepository;
import com.menta.auth.application.port.out.RateLimitDecision;
import com.menta.auth.domain.exception.PasswordResetRateLimitedException;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.domain.repository.UserRepository;
import com.menta.shared.domain.vo.Email;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Implementation of RequestPasswordResetUseCase (US-AUTH-005).
 *
 * <p>Returns the exact same {@link RequestPasswordResetResult} for a
 * nonexistent email and for every non-{@code ACTIVE} status alike — never
 * only the two the issue named (LOCKED, INACTIVE). A pending-activation
 * account has not yet proven email ownership and a suspended one is
 * administratively frozen; letting either bootstrap a password reset would
 * be its own hole, so the rule is "ACTIVE only", not an enumerated allowlist
 * of statuses to exclude. Only an ACTIVE account causes a persistence
 * side-effect: prior active tokens are invalidated and a fresh one is issued
 * through {@link PasswordResetTokenIssuer} (generate/hash/encrypt/persist/
 * outbox), the sequence the reset an administrator asks for shares.
 * A demo account (see {@link User#isDemo()}) is treated like a
 * non-deliverable one: nothing is issued or enqueued, yet the response is the same.
 * Atomicity is NOT provided here: the caller MUST wrap this
 * use case with a transactional decorator.</p>
 */
public class RequestPasswordResetUseCaseImpl implements RequestPasswordResetUseCase {

    private static final Logger log = LoggerFactory.getLogger(RequestPasswordResetUseCaseImpl.class);

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordResetRequestRateLimitPort rateLimitPort;
    private final Clock clock;
    /** The generate/hash/encrypt/persist/outbox sequence, shared with the reset an administrator asks for. */
    private final PasswordResetTokenIssuer passwordResetTokenIssuer;

    public RequestPasswordResetUseCaseImpl(
        UserRepository userRepository,
        PasswordResetTokenRepository passwordResetTokenRepository,
        PasswordResetTokenGenerator passwordResetTokenGenerator,
        PasswordResetTokenHasher passwordResetTokenHasher,
        PasswordResetDeliveryCipher passwordResetDeliveryCipher,
        PasswordResetRequestRateLimitPort rateLimitPort,
        OutboxAppender outboxAppender,
        Clock clock,
        Duration resetTokenTtl
    ) {
        this.userRepository = userRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.rateLimitPort = rateLimitPort;
        this.clock = clock;
        this.passwordResetTokenIssuer = new PasswordResetTokenIssuer(
            passwordResetTokenRepository, passwordResetTokenGenerator, passwordResetTokenHasher,
            passwordResetDeliveryCipher, outboxAppender, resetTokenTtl
        );
    }

    @Override
    public RequestPasswordResetResult request(RequestPasswordResetCommand command) {
        Email email = Email.of(command.email());

        RateLimitDecision decision = rateLimitPort.consume(
            emailFingerprint(email), command.clientFingerprint()
        );
        if (!decision.isAllowed()) {
            throw new PasswordResetRateLimitedException(decision.getRetryAfter());
        }

        Optional<User> maybeUser = userRepository.findByEmail(email);
        if (maybeUser.isPresent() && maybeUser.get().getStatus() == UserStatus.ACTIVE) {
            if (maybeUser.get().isDemo()) {
                // Demo accounts receive no email: issue no token and enqueue nothing. The caller still gets
                // the uniform response, and the log line carries no identity data.
                log.info("Password reset email skipped for a demo account");
            } else {
                issueResetToken(maybeUser.get());
            }
        }

        // Uniform outcome: identical for nonexistent and any non-ACTIVE
        // account — the caller cannot enumerate accounts or their status
        // from this return value.
        return RequestPasswordResetResult.ACKNOWLEDGED;
    }

    private void issueResetToken(User user) {
        Instant now = clock.now();
        passwordResetTokenRepository.invalidateActiveByUserId(user.getId(), now);
        passwordResetTokenIssuer.issueFor(user, now);
    }

    /** Non-reversible SHA-256 fingerprint of the email (mirrors {@code RegisterUserUseCaseImpl}). */
    private String emailFingerprint(Email email) {
        return com.menta.auth.domain.crypto.Sha256Hex.hash(email.getValue());
    }
}
