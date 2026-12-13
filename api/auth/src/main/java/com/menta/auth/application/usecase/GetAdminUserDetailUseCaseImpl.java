package com.menta.auth.application.usecase;

import com.menta.auth.application.dto.AdminUserDetail;
import com.menta.auth.application.dto.AdminUserHistoryEntry;
import com.menta.auth.application.dto.UserAuditEntry;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.in.GetAdminUserDetailUseCase;
import com.menta.auth.application.port.out.UserAdminRepository;
import com.menta.auth.application.port.out.UserAuditRepository;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.User;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserProfile;
import com.menta.auth.domain.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link GetAdminUserDetailUseCase} (#911): the account and the latest
 * {@value AdminUserDetail#HISTORY_LIMIT} entries of its audit trail, newest first.
 *
 * <p>The actors are resolved to their emails with one query for all of them; an actor whose account no longer exists
 * (or never did) reads as {@code null}. Ids of other users never leave this use case. The read is not atomic on its
 * own: the caller wraps it in a read-only transaction so the account and its history come from one snapshot.
 */
@RequiredArgsConstructor
public class GetAdminUserDetailUseCaseImpl implements GetAdminUserDetailUseCase {

    private final UserRepository userRepository;
    private final UserAuditRepository userAuditRepository;
    private final UserAdminRepository userAdminRepository;

    @Override
    public AdminUserDetail get(UUID userId) {
        UserId id = UserId.of(userId);
        User user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
        List<UserAuditEntry> entries = userAuditRepository.findLatestByUserId(id, AdminUserDetail.HISTORY_LIMIT);
        Map<String, String> actorEmails = actorEmails(entries);
        List<AdminUserHistoryEntry> history = entries.stream()
            .map(entry -> new AdminUserHistoryEntry(
                entry.action(), entry.previousValue(), entry.newValue(),
                actorEmails.get(entry.actorId().toString()), entry.occurredAt()
            ))
            .toList();
        UserProfile profile = user.getProfile().orElse(null);
        return new AdminUserDetail(
            id.getValue().toString(),
            user.getEmail().getValue(),
            profile == null ? null : profile.firstName(),
            profile == null ? null : profile.lastName(),
            user.getRole(),
            user.getStatus(),
            user.isDemo(),
            user.isMustSetPassword(),
            user.getCreatedAt(),
            history
        );
    }

    /** The emails of the actors that still have an account, by id; one query whatever the number of entries. */
    private Map<String, String> actorEmails(List<UserAuditEntry> entries) {
        if (entries.isEmpty()) {
            return Map.of();
        }
        List<UserId> actorIds = entries.stream().map(UserAuditEntry::actorId).distinct().map(UserId::of).toList();
        return userAdminRepository.findSummariesByIds(actorIds).stream()
            .collect(Collectors.toMap(UserSummary::id, UserSummary::email));
    }
}
