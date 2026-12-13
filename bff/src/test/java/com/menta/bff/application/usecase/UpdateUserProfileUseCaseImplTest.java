package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.dto.UserStatus;
import com.menta.bff.application.dto.UserSummary;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.usecase.UpdateUserProfileResult.Outcome;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("UpdateUserProfileUseCase")
class UpdateUserProfileUseCaseImplTest {

    private static final String TOKEN = "access-token-abc";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";

    @Mock
    private AdminUsersApiClient adminUsersApiClient;

    private UpdateUserProfileUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new UpdateUserProfileUseCaseImpl(adminUsersApiClient);
    }

    private static UserSummary account(String first, String last) {
        return new UserSummary(USER_ID, "ada@example.com", first, last, UserRole.STUDENT, UserStatus.ACTIVE,
                Instant.parse("2026-11-10T09:30:00Z"));
    }

    @Test
    @DisplayName("sends the trimmed names with a normalized id and names the account in the result")
    void updatesTheProfile() {
        when(adminUsersApiClient.updateProfile(TOKEN, USER_ID, "Grace", "Hopper"))
                .thenReturn(account("Grace", "Hopper"));

        UpdateUserProfileResult result =
                useCase.execute(TOKEN, "  " + USER_ID.toUpperCase() + " ", " Grace ", "Hopper  ");

        assertThat(result.outcome()).isEqualTo(Outcome.UPDATED);
        assertThat(result.displayName()).isEqualTo("Grace Hopper");
        verify(adminUsersApiClient).updateProfile(TOKEN, USER_ID, "Grace", "Hopper");
    }

    @Test
    @DisplayName("an answer without names still reads as updated, named by the account's email")
    void answerWithoutNames() {
        when(adminUsersApiClient.updateProfile(TOKEN, USER_ID, "Grace", "Hopper"))
                .thenReturn(account(null, " "));

        assertThat(useCase.execute(TOKEN, USER_ID, "Grace", "Hopper").displayName()).isEqualTo("ada@example.com");
    }

    @ParameterizedTest(name = "token [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("without an access token it is unavailable and the API is not called")
    void noToken(String token) {
        assertThat(useCase.execute(token, USER_ID, "Grace", "Hopper").outcome()).isEqualTo(Outcome.UNAVAILABLE);
        verifyNoInteractions(adminUsersApiClient);
    }

    @ParameterizedTest(name = "id [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"nuevo", "not-a-uuid", "../x"})
    @DisplayName("an id that is not a UUID is not found, and the API is not called")
    void malformedId(String id) {
        assertThat(useCase.execute(TOKEN, id, "Grace", "Hopper").outcome()).isEqualTo(Outcome.USER_NOT_FOUND);
        verifyNoInteractions(adminUsersApiClient);
    }

    @ParameterizedTest(name = "[{index}] first [{0}] last [{1}]")
    @org.junit.jupiter.params.provider.CsvSource(
            value = {"null,Hopper", "'  ',Hopper", "Grace,null", "Grace,'  '"}, nullValues = "null")
    @DisplayName("a missing or blank name is invalid and the API is not called")
    void blankNames(String first, String last) {
        assertThat(useCase.execute(TOKEN, USER_ID, first, last).outcome()).isEqualTo(Outcome.INVALID);
        verifyNoInteractions(adminUsersApiClient);
    }

    @Test
    @DisplayName("a name over 100 characters is invalid and the API is not called")
    void tooLongName() {
        assertThat(useCase.execute(TOKEN, USER_ID, "x".repeat(101), "Hopper").outcome()).isEqualTo(Outcome.INVALID);
        assertThat(useCase.execute(TOKEN, USER_ID, "Grace", "x".repeat(101)).outcome()).isEqualTo(Outcome.INVALID);
        verifyNoInteractions(adminUsersApiClient);
    }

    @Test
    @DisplayName("each failure of the port reads as the result that names it")
    void failuresAreResults() {
        when(adminUsersApiClient.updateProfile(TOKEN, USER_ID, "A", "B"))
                .thenThrow(new AdminUsersApiClient.UserNotFoundException("x"))
                .thenThrow(new AdminUsersApiClient.UserIsDemoException("x"))
                .thenThrow(new AdminUsersApiClient.InvalidRequestException("x"))
                .thenThrow(new AdminUsersApiClient.ServiceUnavailableException("x"));

        assertThat(useCase.execute(TOKEN, USER_ID, "A", "B").outcome()).isEqualTo(Outcome.USER_NOT_FOUND);
        assertThat(useCase.execute(TOKEN, USER_ID, "A", "B").outcome()).isEqualTo(Outcome.DEMO);
        assertThat(useCase.execute(TOKEN, USER_ID, "A", "B").outcome()).isEqualTo(Outcome.INVALID);
        assertThat(useCase.execute(TOKEN, USER_ID, "A", "B").outcome()).isEqualTo(Outcome.UNAVAILABLE);
    }
}
