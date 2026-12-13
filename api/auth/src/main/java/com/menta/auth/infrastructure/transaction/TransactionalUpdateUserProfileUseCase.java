package com.menta.auth.infrastructure.transaction;

import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.in.UpdateUserProfileUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional decorator for {@link UpdateUserProfileUseCase} (#917).
 *
 * <p>The row lock that serializes edits of the same user lasts until this transaction ends, and the update and its
 * audit entry must commit together or not at all.
 */
@RequiredArgsConstructor
public class TransactionalUpdateUserProfileUseCase implements UpdateUserProfileUseCase {

    private final UpdateUserProfileUseCase delegate;

    @Override
    @Transactional
    public UserSummary updateProfile(UpdateUserProfileCommand command) {
        return delegate.updateProfile(command);
    }
}
