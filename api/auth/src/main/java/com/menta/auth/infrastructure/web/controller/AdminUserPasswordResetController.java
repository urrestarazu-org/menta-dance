package com.menta.auth.infrastructure.web.controller;

import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.dto.PasswordResetDelivery;
import com.menta.auth.application.port.in.AdminPasswordResetUseCase;
import com.menta.auth.infrastructure.web.dto.AdminPasswordResetRequest;
import com.menta.auth.infrastructure.web.dto.AdminPasswordResetResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP adapter for an administrator letting a user choose a new password (#911),
 * {@code POST /api/v1/admin/users/{userId}/password-reset}. It sits beside {@link AdminUserController}, under the
 * same base path and the same {@link AdminUserExceptionHandler}.
 *
 * <p>{@code SecurityConfig}'s generic {@code /api/v1/admin/**} rule already restricts this path to
 * {@code ROLE_ADMIN}; no matcher is added here. The {@code EMAIL} delivery answers {@code 202}: the email is queued,
 * not sent yet. The {@code LINK} delivery answers {@code 200} with the single-use link, the only copy of the token,
 * so every answer is {@code Cache-Control: no-store}. Nothing here logs.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
@AdminUserEndpoint
@RequiredArgsConstructor
public class AdminUserPasswordResetController {

    private final AdminPasswordResetUseCase adminPasswordResetUseCase;

    /** Issues the password-reset (or activation) token of the user and delivers it as asked. */
    @PostMapping("/{userId}/password-reset")
    public ResponseEntity<AdminPasswordResetResponse> issue(
        @PathVariable UUID userId,
        @Valid @RequestBody AdminPasswordResetRequest request,
        Authentication authentication
    ) {
        UUID actorId = UUID.fromString(authentication.getName());
        AdminPasswordResetResult result = adminPasswordResetUseCase.issue(
            new AdminPasswordResetCommand(actorId, userId, request.delivery())
        );
        HttpStatus status = result.delivery() == PasswordResetDelivery.EMAIL ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status)
            .cacheControl(CacheControl.noStore())
            .body(AdminPasswordResetResponse.from(result));
    }
}
