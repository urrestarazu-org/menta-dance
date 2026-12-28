package com.menta.auth.infrastructure.web.controller;

import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.port.in.UpdateUserProfileUseCase;
import com.menta.auth.infrastructure.web.dto.UpdateUserProfileRequest;
import com.menta.auth.infrastructure.web.dto.UserSummaryResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP adapter for an administrator changing the first and last name of a user (#917). It lives apart from
 * {@link AdminUserController} like the password reset: same base path and the same
 * {@link AdminUserExceptionHandler}.
 *
 * <p>{@code SecurityConfig}'s generic {@code /api/v1/admin/**} rule already restricts this path to
 * {@code ROLE_ADMIN}; no matcher is added here. Nothing here logs: the names are personal data.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
@AdminUserEndpoint
@RequiredArgsConstructor
public class AdminUserProfileController {

    private final UpdateUserProfileUseCase updateUserProfileUseCase;

    /** Changes the first and last name of the user; no session is closed. */
    @PatchMapping("/{userId}/profile")
    public ResponseEntity<UserSummaryResponse> updateProfile(
        @PathVariable UUID userId,
        @Valid @RequestBody UpdateUserProfileRequest request,
        Authentication authentication
    ) {
        UUID actorId = UUID.fromString(authentication.getName());
        return ResponseEntity.ok(UserSummaryResponse.from(
            updateUserProfileUseCase.updateProfile(
                new UpdateUserProfileCommand(actorId, userId, request.firstName(), request.lastName())
            )
        ));
    }
}
