package com.menta.auth.infrastructure.web.controller;

import com.menta.auth.application.port.in.GetAdminUserDetailUseCase;
import com.menta.auth.infrastructure.web.dto.AdminUserDetailResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP adapter for an administrator reading one account (#911), {@code GET /api/v1/admin/users/{userId}}: the
 * fields of a list row, {@code mustSetPassword} and the latest changes of its audit trail. It sits beside
 * {@link AdminUserController}, under the same base path and the same {@link AdminUserExceptionHandler}.
 *
 * <p>{@code SecurityConfig}'s generic {@code /api/v1/admin/**} rule already restricts this path to
 * {@code ROLE_ADMIN}. The answer holds personal data of a third person, so it is {@code Cache-Control: no-store}.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
@AdminUserEndpoint
@RequiredArgsConstructor
public class AdminUserDetailController {

    private final GetAdminUserDetailUseCase getAdminUserDetailUseCase;

    /** Reads the account and its latest changes, newest first. */
    @GetMapping("/{userId}")
    public ResponseEntity<AdminUserDetailResponse> get(@PathVariable UUID userId) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(AdminUserDetailResponse.from(getAdminUserDetailUseCase.get(userId)));
    }
}
