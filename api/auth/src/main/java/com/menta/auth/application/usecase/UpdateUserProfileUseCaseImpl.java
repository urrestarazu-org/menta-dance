package com.menta.auth.application.usecase;

import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.in.UpdateUserProfileUseCase;
import com.menta.auth.application.port.out.Clock;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.domain.exception.DemoUserProfileNotEditableException;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserProfile;
import com.menta.auth.domain.repository.UserRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link UpdateUserProfileUseCase} (#917).
 *
 * <p>The name is not part of the access token (the role is), so unlike a role change this closes no session and
 * does not bump the token version. The names follow the same rules as the account creation ({@link UserProfile}).
 * Names the user already has are an idempotent success with no write and no audit entry, so the trail only holds
 * real changes. The audit values are the full names; they are personal data, so nothing here logs them.
 *
 * <p>The target row is read with a write lock so two concurrent edits queue up and each audits the name it
 * replaced. Nothing here is atomic on its own: the caller MUST wrap this use case in a transaction, so the update
 * and its audit entry commit together.
 */
@RequiredArgsConstructor
public class UpdateUserProfileUseCaseImpl implements UpdateUserProfileUseCase {

    private final UserAdminRepository userAdminRepository;
    private final UserRepository userRepository;
    private final UserAuditRepository userAuditRepository;
    private final Clock clock;

    @Override
    public UserSummary updateProfile(UpdateUserProfileCommand command) {
        UserId targetId = UserId.of(command.targetUserId());
        User user = userAdminRepository.findByIdForUpdate(targetId)
            .orElseThrow(() -> new UserNotFoundException(targetId));
        if (user.isDemo()) {
            throw new DemoUserProfileNotEditableException();
        }

        String previousName = user.getProfile().map(UpdateUserProfileUseCaseImpl::fullName).orElse(null);
        Instant now = clock.now();
        if (!user.rename(command.firstName(), command.lastName(), now)) {
            return UserSummary.from(user);
        }

        User saved = userRepository.save(user);
        userAuditRepository.append(
            saved.getId(), command.actorId(), UserAuditRepository.PROFILE_CHANGED,
            previousName, fullName(saved.getProfile().orElseThrow()), now
        );
        return UserSummary.from(saved);
    }

    private static String fullName(UserProfile profile) {
        return profile.firstName() + " " + profile.lastName();
    }
}
