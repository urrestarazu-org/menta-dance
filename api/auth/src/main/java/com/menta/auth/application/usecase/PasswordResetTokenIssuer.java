package com.menta.auth.application.usecase;

import com.menta.auth.application.contract.AuthOutboxEventTypes;
import com.menta.auth.application.port.out.DeliveryEnvelope;
import com.menta.auth.application.port.out.OutboxAppender;
import com.menta.auth.application.port.out.PasswordResetDeliveryCipher;
import com.menta.auth.application.port.out.PasswordResetTokenGenerator;
import com.menta.auth.application.port.out.PasswordResetTokenHasher;
import com.menta.auth.application.port.out.PasswordResetTokenRepository;
import com.menta.auth.domain.model.PasswordResetToken;
import com.menta.auth.domain.model.User;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

/**
 * Issues password-reset tokens: generate, hash and persist, then either queue the email that carries the raw token
 * or hand the raw token to the caller. It is the one place this sequence lives, shared by the self-service
 * {@code forgot-password} flow and the reset an administrator asks for, so both use the same generator, hasher
 * and TTL ({@code auth.password-reset.token-ttl}).
 *
 * <p>It does not invalidate the user's earlier tokens: the caller decides that, as with
 * {@link ActivationTokenIssuer}. Nothing here is atomic on its own: the caller MUST run inside a transaction, so the
 * token and the outbox event commit together. The outbox event carries only the token id, never the raw token.
 */
@RequiredArgsConstructor
public class PasswordResetTokenIssuer {

    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordResetTokenGenerator passwordResetTokenGenerator;
    private final PasswordResetTokenHasher passwordResetTokenHasher;
    private final PasswordResetDeliveryCipher passwordResetDeliveryCipher;
    private final OutboxAppender outboxAppender;
    /** TTL for a freshly-issued reset token (US-AUTH-005/006: 1 hour). */
    private final Duration resetTokenTtl;

    /**
     * Issues a token and queues the reset email: the raw token is stored only inside the encrypted delivery
     * envelope, which the mail handler clears once the message is accepted.
     *
     * @param user the account whose password the token resets
     * @param now the instant the token is issued at, as decided by the caller
     * @return the stored token
     */
    public PasswordResetToken issueFor(User user, Instant now) {
        String rawToken = passwordResetTokenGenerator.generate();
        PasswordResetToken token = newToken(user, rawToken, now);
        DeliveryEnvelope deliveryEnvelope = passwordResetDeliveryCipher.encrypt(
            user.getEmail().getValue() + "|" + rawToken
        );
        PasswordResetToken savedToken = passwordResetTokenRepository.save(token, deliveryEnvelope);

        outboxAppender.append(
            AuthOutboxEventTypes.PASSWORD_RESET_REQUESTED,
            savedToken.getId().toString(),
            "{\"passwordResetTokenId\":\"" + savedToken.getId() + "\"}"
        );
        return savedToken;
    }

    /**
     * Issues a token that is handed to the caller instead of emailed. Only its hash is persisted: no delivery
     * envelope, no outbox event, so the returned raw token is the only copy that exists.
     *
     * @param user the account whose password the token resets
     * @param now the instant the token is issued at, as decided by the caller
     * @return the raw token and its expiry
     */
    public HandoverToken issueForHandover(User user, Instant now) {
        String rawToken = passwordResetTokenGenerator.generate();
        PasswordResetToken savedToken = passwordResetTokenRepository.saveWithoutDelivery(
            newToken(user, rawToken, now)
        );
        return new HandoverToken(rawToken, savedToken.getExpiresAt());
    }

    private PasswordResetToken newToken(User user, String rawToken, Instant now) {
        return PasswordResetToken.issue(
            user.getId(), passwordResetTokenHasher.hash(rawToken), now.plus(resetTokenTtl), now
        );
    }
}
