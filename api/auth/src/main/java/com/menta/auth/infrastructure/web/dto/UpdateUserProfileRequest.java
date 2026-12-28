package com.menta.auth.infrastructure.web.dto;

import com.menta.auth.domain.model.UserProfile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PATCH /api/v1/admin/users/{userId}/profile} (#917). The same rules as the account creation
 * ({@link CreateUserRequest}), which the domain ({@link UserProfile}) enforces again.
 */
public record UpdateUserProfileRequest(
    @NotBlank @Size(max = UserProfile.NAME_MAX_LENGTH) String firstName,
    @NotBlank @Size(max = UserProfile.NAME_MAX_LENGTH) String lastName
) {

    /** Never prints the personal data held by this record. */
    @Override
    public String toString() {
        return "UpdateUserProfileRequest{firstName=***, lastName=***}";
    }
}
