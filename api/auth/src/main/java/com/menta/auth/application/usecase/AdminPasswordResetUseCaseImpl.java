package com.menta.auth.application.usecase;

import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.dto.PasswordResetDelivery;
import com.menta.auth.application.dto.PasswordResetKind;
import com.menta.auth.application.port.in.AdminPasswordResetUseCase;
import com.menta.auth.application.port.out.AccountTokenLinkBuilder;
import com.menta.auth.application.port.out.ActivationTokenRepository;
import com.menta.auth.application.port.out.Clock;
import com.menta.auth.application.port.out.PasswordResetTokenRepository;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.domain.exception.UserIsDemoException;
import com.menta.auth.domain.exception.UserNotEligibleForPasswordResetException;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link AdminPasswordResetUseCase} (#911): an administrator lets a user choose their own
 * password, either through the usual email or through a single-use link handed over by other means. There is no
 * default nor temporary password: the administrator never learns nor sets one.
 *
 * <p>The account status decides which token is issued. {@code ACTIVE} gets a password-reset token, with the same
 * generator, hasher and TTL as the self-service {@code forgot-password} flow ({@link PasswordResetTokenIssuer}).
 * {@code PENDING_ACTIVATION} gets a fresh activation token ({@link ActivationTokenIssuer}): the holder chooses the
 * password while activating. Either way the user's earlier active tokens of that kind are invalidated first, so only
 * the newest link works. A demo account, and an {@code INACTIVE}, {@code SUSPENDED} or {@code LOCKED} one, are
 * refused without issuing anything: a reset would not let a frozen account in anyway, and must never be a way around
 * the freeze. Unlike the self-service flows, the answer is explicit and not uniform: the caller is an authenticated
 * administrator who already sees every account, so there is nothing to enumerate.
 *
 * <p>The {@code EMAIL} delivery stores the raw token encrypted for the mail handler and appends the usual outbox
 * event, so the existing handlers send the usual email. The {@code LINK} delivery stores only the hash and appends no
 * event: the raw token exists once, inside the returned link, built by {@link AccountTokenLinkBuilder} with the same
 * configuration as the emailed links. Nothing here logs; the token never reaches a log, an exception or the audit.
 *
 * <p>There is deliberately no rate limiter: the endpoint is reachable only by an {@code ADMIN} and every issue is
 * audited in {@code auth_user_audit} ({@link UserAuditRepository#PASSWORD_RESET_ISSUED}, value
 * {@code <delivery>:<kind>}). An administrator may target their own account, as any other.
 *
 * <p>The target row is read with a write lock, so two administrators issuing for the same user at once queue up and
 * the second one's invalidation sees the first one's token. Nothing here is atomic on its own: the caller MUST wrap
 * this use case in a transaction, like every other write use case in this module.
 */
@RequiredArgsConstructor
public class AdminPasswordResetUseCaseImpl implements AdminPasswordResetUseCase {

    private final UserAdminRepository userAdminRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final ActivationTokenRepository activationTokenRepository;
    private final PasswordResetTokenIssuer passwordResetTokenIssuer;
    private final ActivationTokenIssuer activationTokenIssuer;
    private final AccountTokenLinkBuilder accountTokenLinkBuilder;
    private final UserAuditRepository userAuditRepository;
    private final Clock clock;

    @Override
    public AdminPasswordResetResult issue(AdminPasswordResetCommand command) {
        UserId targetId = UserId.of(command.targetUserId());
        User user = userAdminRepository.findByIdForUpdate(targetId)
            .orElseThrow(() -> new UserNotFoundException(targetId));
        if (user.isDemo()) {
            throw new UserIsDemoException();
        }

        Instant now = clock.now();
        AdminPasswordResetResult result = switch (user.getStatus()) {
            case ACTIVE -> issuePasswordReset(user, command.delivery(), now);
            case PENDING_ACTIVATION -> issueActivation(user, command.delivery(), now);
            default -> throw new UserNotEligibleForPasswordResetException(user.getStatus());
        };

        userAuditRepository.append(
            user.getId(), command.actorId(), UserAuditRepository.PASSWORD_RESET_ISSUED,
            null, result.delivery().name() + ":" + result.kind().name(), now
        );
        return result;
    }

    private AdminPasswordResetResult issuePasswordReset(User user, PasswordResetDelivery delivery, Instant now) {
        passwordResetTokenRepository.invalidateActiveByUserId(user.getId(), now);
        if (delivery == PasswordResetDelivery.EMAIL) {
            return AdminPasswordResetResult.emailed(
                PasswordResetKind.PASSWORD_RESET, passwordResetTokenIssuer.issueFor(user, now).getExpiresAt()
            );
        }
        HandoverToken token = passwordResetTokenIssuer.issueForHandover(user, now);
        return AdminPasswordResetResult.linked(
            PasswordResetKind.PASSWORD_RESET, token.expiresAt(),
            accountTokenLinkBuilder.passwordResetLink(token.rawToken())
        );
    }

    private AdminPasswordResetResult issueActivation(User user, PasswordResetDelivery delivery, Instant now) {
        activationTokenRepository.invalidateActiveByUserId(user.getId(), now);
        if (delivery == PasswordResetDelivery.EMAIL) {
            return AdminPasswordResetResult.emailed(
                PasswordResetKind.ACTIVATION, activationTokenIssuer.issueFor(user, now).getExpiresAt()
            );
        }
        HandoverToken token = activationTokenIssuer.issueForHandover(user, now);
        return AdminPasswordResetResult.linked(
            PasswordResetKind.ACTIVATION, token.expiresAt(), accountTokenLinkBuilder.activationLink(token.rawToken())
        );
    }
}
