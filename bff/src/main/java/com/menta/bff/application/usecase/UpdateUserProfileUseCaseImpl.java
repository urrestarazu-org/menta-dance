package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.UserSummary;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.usecase.UpdateUserProfileResult.Outcome;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link UpdateUserProfileUseCase}. Whether the account exists, is a demo account and whether
 * the names are acceptable is decided by the Auth API; this class only refuses what can never be sent and
 * translates the port's failures into results. A failure is logged by its class only: neither the token nor the
 * account (id, names) may reach a log.
 */
@Slf4j
@RequiredArgsConstructor
public class UpdateUserProfileUseCaseImpl implements UpdateUserProfileUseCase {

    /** Same bound as the Auth API and the account creation. */
    static final int NAME_MAX_LENGTH = 100;

    private final AdminUsersApiClient adminUsersApiClient;

    @Override
    public UpdateUserProfileResult execute(String accessToken, String userId, String firstName, String lastName) {
        if (accessToken == null || accessToken.isBlank()) {
            return UpdateUserProfileResult.of(Outcome.UNAVAILABLE);
        }
        String id = UuidFormat.normalize(userId);
        if (id == null) {
            return UpdateUserProfileResult.of(Outcome.USER_NOT_FOUND);
        }
        String cleanFirstName = strip(firstName);
        String cleanLastName = strip(lastName);
        if (!isValidName(cleanFirstName) || !isValidName(cleanLastName)) {
            return UpdateUserProfileResult.of(Outcome.INVALID);
        }
        try {
            UserSummary account = adminUsersApiClient.updateProfile(accessToken, id, cleanFirstName, cleanLastName);
            return UpdateUserProfileResult.updated(displayName(account));
        } catch (AdminUsersApiClient.UserNotFoundException e) {
            return UpdateUserProfileResult.of(Outcome.USER_NOT_FOUND);
        } catch (AdminUsersApiClient.UserIsDemoException e) {
            return UpdateUserProfileResult.of(Outcome.DEMO);
        } catch (AdminUsersApiClient.InvalidRequestException e) {
            log.warn("Profile change refused by the Auth API: {}", e.getClass().getSimpleName());
            return UpdateUserProfileResult.of(Outcome.INVALID);
        } catch (AdminUsersApiClient.ServiceUnavailableException e) {
            log.warn("Profile change unavailable: {}", e.getClass().getSimpleName());
            return UpdateUserProfileResult.of(Outcome.UNAVAILABLE);
        }
    }

    private static boolean isValidName(String name) {
        return !name.isEmpty() && name.length() <= NAME_MAX_LENGTH;
    }

    private static String strip(String value) {
        return value == null ? "" : value.strip();
    }

    private static String displayName(UserSummary account) {
        return Stream.of(account.firstName(), account.lastName())
                .filter(part -> part != null && !part.isBlank())
                .map(String::strip)
                .reduce((first, last) -> first + " " + last)
                .orElse(account.email());
    }
}
