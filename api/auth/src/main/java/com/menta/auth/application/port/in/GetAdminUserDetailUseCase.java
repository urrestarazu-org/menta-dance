package com.menta.auth.application.port.in;

import com.menta.auth.application.dto.AdminUserDetail;
import java.util.UUID;

/** Application-layer entry point for an administrator reading one account and its latest changes. */
public interface GetAdminUserDetailUseCase {

    /**
     * Reads the account and the latest entries of its audit trail.
     *
     * @return the detail, with the history newest first
     * @throws com.menta.auth.domain.exception.UserNotFoundException when the user does not exist
     */
    AdminUserDetail get(UUID userId);
}
