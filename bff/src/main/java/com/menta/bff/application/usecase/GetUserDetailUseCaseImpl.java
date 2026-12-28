package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.UserDetail;
import com.menta.bff.application.dto.UserHistoryEntry;
import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.dto.UserStatus;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.usecase.UserDetailView.Outcome;
import com.menta.bff.application.usecase.UserDetailView.PasswordActions;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link GetUserDetailUseCase} (#911). The account and its history come from the Auth API in one
 * answer, so there is no partial page: either all of it or a notice. This class words it: names, role and status
 * labels, days and moments in the academy's zone, the history in Spanish, and which password actions the page may
 * offer. A failure is logged by its class only: neither the token nor the account may reach a log.
 */
@Slf4j
@RequiredArgsConstructor
public class GetUserDetailUseCaseImpl implements GetUserDetailUseCase {

    static final String NO_NAME = "Sin nombre";
    static final String UNKNOWN_ACTOR = "Cuenta eliminada/desconocida";
    private static final String ROLE_CHANGED = "ROLE_CHANGED";
    private static final String USER_CREATED = "USER_CREATED";
    private static final String PASSWORD_RESET_ISSUED = "PASSWORD_RESET_ISSUED";
    private static final String PROFILE_CHANGED = "PROFILE_CHANGED";
    private static final Locale AR = Locale.forLanguageTag("es-AR");
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", AR);
    private static final DateTimeFormatter MOMENT_FORMAT =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", AR);

    private final AdminUsersApiClient adminUsersApiClient;
    private final ZoneId displayZone;

    @Override
    public UserDetailView execute(String accessToken, String userId) {
        String id = UuidFormat.normalize(userId);
        if (id == null) {
            return UserDetailView.of(Outcome.NOT_FOUND);
        }
        if (accessToken == null || accessToken.isBlank()) {
            return UserDetailView.of(Outcome.UNAVAILABLE);
        }
        try {
            return toView(id, adminUsersApiClient.getUser(accessToken, id));
        } catch (AdminUsersApiClient.UserNotFoundException e) {
            return UserDetailView.of(Outcome.NOT_FOUND);
        } catch (AdminUsersApiClient.InvalidRequestException | AdminUsersApiClient.ServiceUnavailableException e) {
            log.warn("User detail unavailable: {}", e.getClass().getSimpleName());
            return UserDetailView.of(Outcome.UNAVAILABLE);
        }
    }

    private UserDetailView toView(String id, UserDetail user) {
        ZonedDateTime createdAt = user.createdAt().atZone(displayZone);
        return new UserDetailView(Outcome.FOUND, id, user.email(), displayName(user), strip(user.firstName()),
                strip(user.lastName()), user.role(), user.status(),
                user.demo(), user.mustSetPassword(), createdAt.toLocalDate(), DAY_FORMAT.format(createdAt),
                passwordActions(user), user.history().stream().map(this::toRow).toList());
    }

    private static PasswordActions passwordActions(UserDetail user) {
        if (user.demo()) {
            return PasswordActions.NONE_DEMO;
        }
        if (user.status() == UserStatus.ACTIVE) {
            return PasswordActions.PASSWORD_RESET;
        }
        return user.status() == UserStatus.PENDING_ACTIVATION
                ? PasswordActions.ACTIVATION : PasswordActions.NONE_STATUS;
    }

    private static String strip(String name) {
        return name == null ? "" : name.strip();
    }

    private static String displayName(UserDetail user) {
        return Stream.of(user.firstName(), user.lastName())
                .filter(part -> part != null && !part.isBlank())
                .map(String::strip)
                .reduce((first, last) -> first + " " + last)
                .orElse(NO_NAME);
    }

    private UserHistoryRow toRow(UserHistoryEntry entry) {
        return new UserHistoryRow(entry.occurredAt().toString(),
                MOMENT_FORMAT.format(entry.occurredAt().atZone(displayZone)), actionLabel(entry.action()),
                detail(entry), entry.actorEmail() == null ? UNKNOWN_ACTOR : entry.actorEmail());
    }

    private static String actionLabel(String action) {
        return switch (action) {
            case ROLE_CHANGED -> "Cambio de rol";
            case PASSWORD_RESET_ISSUED -> "Restablecimiento de contraseña";
            case USER_CREATED -> "Alta de la cuenta";
            case PROFILE_CHANGED -> "Cambio de nombre";
            default -> action;
        };
    }

    private static String detail(UserHistoryEntry entry) {
        return switch (entry.action()) {
            case ROLE_CHANGED -> roleLabel(entry.previousValue()) + " → " + roleLabel(entry.newValue());
            case USER_CREATED -> "Rol inicial: " + roleLabel(entry.newValue());
            case PASSWORD_RESET_ISSUED -> passwordResetDetail(entry.newValue());
            case PROFILE_CHANGED -> (entry.previousValue() == null ? NO_NAME : entry.previousValue()) + " → "
                    + (entry.newValue() == null ? "—" : entry.newValue());
            default -> rawDetail(entry.previousValue(), entry.newValue());
        };
    }

    /** A role the BFF knows reads as its label; anything else as the API wrote it, or a dash when missing. */
    private static String roleLabel(String role) {
        if (role == null) {
            return "—";
        }
        return Stream.of(UserRole.values()).filter(known -> known.name().equals(role))
                .map(UserRole::getLabel).findFirst().orElse(role);
    }

    /** {@code <delivery>:<kind>}, e.g. {@code LINK:ACTIVATION}; anything else is shown as the API wrote it. */
    private static String passwordResetDetail(String value) {
        if (value == null) {
            return "";
        }
        String[] parts = value.split(":", -1);
        String delivery = parts.length == 2 ? deliveryLabel(parts[0]) : null;
        if (delivery == null || !List.of("PASSWORD_RESET", "ACTIVATION").contains(parts[1])) {
            return value;
        }
        return "ACTIVATION".equals(parts[1]) ? delivery + " de activación" : delivery;
    }

    private static String deliveryLabel(String delivery) {
        return switch (delivery) {
            case "EMAIL" -> "Por correo";
            case "LINK" -> "Con enlace";
            default -> null;
        };
    }

    private static String rawDetail(String previousValue, String newValue) {
        if (previousValue != null && newValue != null) {
            return previousValue + " → " + newValue;
        }
        return previousValue != null ? previousValue : newValue == null ? "" : newValue;
    }
}
