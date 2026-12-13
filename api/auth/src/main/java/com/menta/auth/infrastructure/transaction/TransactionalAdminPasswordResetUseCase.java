package com.menta.auth.infrastructure.transaction;

import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.port.in.AdminPasswordResetUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional decorator for {@link AdminPasswordResetUseCase}.
 *
 * <p>The row lock on the target lasts until this transaction ends, and the invalidation of the earlier tokens, the
 * new token, its outbox event (for the email delivery) and the audit entry must commit together or not at all.
 */
@RequiredArgsConstructor
public class TransactionalAdminPasswordResetUseCase implements AdminPasswordResetUseCase {

    private final AdminPasswordResetUseCase delegate;

    @Override
    @Transactional
    public AdminPasswordResetResult issue(AdminPasswordResetCommand command) {
        return delegate.issue(command);
    }
}
