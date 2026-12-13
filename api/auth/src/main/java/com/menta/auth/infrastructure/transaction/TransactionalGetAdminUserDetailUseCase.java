package com.menta.auth.infrastructure.transaction;

import com.menta.auth.application.dto.AdminUserDetail;
import com.menta.auth.application.port.in.GetAdminUserDetailUseCase;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only transactional decorator for {@link GetAdminUserDetailUseCase}: the account, its audit trail and the
 * emails of the actors are read in one snapshot.
 */
@RequiredArgsConstructor
public class TransactionalGetAdminUserDetailUseCase implements GetAdminUserDetailUseCase {

    private final GetAdminUserDetailUseCase delegate;

    @Override
    @Transactional(readOnly = true)
    public AdminUserDetail get(UUID userId) {
        return delegate.get(userId);
    }
}
