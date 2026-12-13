package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.IssuedPasswordReset;
import com.menta.bff.application.dto.PasswordResetDelivery;
import com.menta.bff.application.dto.PasswordResetKind;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.usecase.IssuePasswordResetResult.Outcome;
import java.time.Instant;
import java.time.ZoneId;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("IssuePasswordResetUseCaseImpl")
class IssuePasswordResetUseCaseImplTest {

    private static final String TOKEN = "access-token";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String LINK = "https://menta.example/restablecer-contrasena/raw-secret";
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-13T16:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    private AdminUsersApiClient client;
    private IssuePasswordResetUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        client = mock(AdminUsersApiClient.class);
        useCase = new IssuePasswordResetUseCaseImpl(client, ZONE);
    }

    @Test
    @DisplayName("a link is issued with its expiry worded in the academy's zone, and never printed")
    void linkIssued() {
        when(client.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK)).thenReturn(
                new IssuedPasswordReset(
                        PasswordResetDelivery.LINK, PasswordResetKind.PASSWORD_RESET, LINK, EXPIRES_AT));

        IssuePasswordResetResult result = useCase.execute(TOKEN, " " + USER_ID.toUpperCase() + " ", "LINK",
                " ada@example.com ");

        assertThat(result.outcome()).isEqualTo(Outcome.LINK_ISSUED);
        assertThat(result.kind()).isEqualTo(PasswordResetKind.PASSWORD_RESET);
        assertThat(result.link()).isEqualTo(LINK);
        assertThat(result.expiresLabel()).isEqualTo("domingo 13 de diciembre a las 13:00");
        assertThat(result.email()).isEqualTo("ada@example.com");
        assertThat(result.toString()).doesNotContain("raw-secret").doesNotContain("ada@example.com");
        verify(client).issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.LINK);
    }

    @Test
    @DisplayName("an email is sent: no link, the kind tells which email")
    void emailSent() {
        when(client.issuePasswordReset(TOKEN, USER_ID, PasswordResetDelivery.EMAIL)).thenReturn(
                new IssuedPasswordReset(
                        PasswordResetDelivery.EMAIL, PasswordResetKind.ACTIVATION, null, EXPIRES_AT));

        IssuePasswordResetResult result = useCase.execute(TOKEN, USER_ID, "EMAIL", "ada@example.com");

        assertThat(result.outcome()).isEqualTo(Outcome.EMAIL_SENT);
        assertThat(result.kind()).isEqualTo(PasswordResetKind.ACTIVATION);
        assertThat(result.link()).isNull();
    }

    @ParameterizedTest(name = "email [{0}] is dropped")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not-an-email", "@example.com"})
    @DisplayName("an email that does not look like one only words the answer without it")
    void unusableEmailIsDropped(String email) {
        when(client.issuePasswordReset(any(), any(), any())).thenReturn(
                new IssuedPasswordReset(PasswordResetDelivery.EMAIL, PasswordResetKind.PASSWORD_RESET, null,
                        EXPIRES_AT));

        assertThat(useCase.execute(TOKEN, USER_ID, "EMAIL", email).email()).isNull();
    }

    @Test
    @DisplayName("an email longer than an email can be is dropped")
    void overlongEmailIsDropped() {
        when(client.issuePasswordReset(any(), any(), any())).thenReturn(
                new IssuedPasswordReset(PasswordResetDelivery.EMAIL, PasswordResetKind.PASSWORD_RESET, null,
                        EXPIRES_AT));

        assertThat(useCase.execute(TOKEN, USER_ID, "EMAIL", "a".repeat(250) + "@x.co").email()).isNull();
    }

    @ParameterizedTest(name = "token [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("without an access token it is unavailable, and the API is not asked")
    void missingToken(String token) {
        assertThat(useCase.execute(token, USER_ID, "LINK", null).outcome()).isEqualTo(Outcome.UNAVAILABLE);
        verifyNoInteractions(client);
    }

    static Stream<Arguments> invalidInput() {
        return Stream.of(
                Arguments.of("not-a-uuid", "LINK"),
                Arguments.of(null, "LINK"),
                Arguments.of(USER_ID, null),
                Arguments.of(USER_ID, "SMS"),
                Arguments.of(USER_ID, "link"),
                Arguments.of(USER_ID, ""));
    }

    @ParameterizedTest(name = "[{index}] id {0}, delivery {1}")
    @MethodSource("invalidInput")
    @DisplayName("an id that is not a UUID or an unknown delivery is invalid, and the API is not asked")
    void invalidInputIsRefused(String id, String delivery) {
        assertThat(useCase.execute(TOKEN, id, delivery, null).outcome()).isEqualTo(Outcome.INVALID);
        verifyNoInteractions(client);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new AdminUsersApiClient.UserNotFoundException("x"), Outcome.USER_NOT_FOUND),
                Arguments.of(new AdminUsersApiClient.UserIsDemoException("x"), Outcome.DEMO),
                Arguments.of(new AdminUsersApiClient.UserNotEligibleForPasswordResetException("x"),
                        Outcome.NOT_ELIGIBLE),
                Arguments.of(new AdminUsersApiClient.InvalidRequestException("x"), Outcome.INVALID),
                Arguments.of(new AdminUsersApiClient.ServiceUnavailableException("x"), Outcome.UNAVAILABLE));
    }

    @ParameterizedTest(name = "{0} reads as {1}")
    @MethodSource("failures")
    @DisplayName("each failure of the port reads as the result that names it, without link or email")
    void failuresAreResults(RuntimeException failure, Outcome outcome) {
        when(client.issuePasswordReset(any(), any(), any())).thenThrow(failure);

        IssuePasswordResetResult result = useCase.execute(TOKEN, USER_ID, "LINK", "ada@example.com");

        assertThat(result.outcome()).isEqualTo(outcome);
        assertThat(result.link()).isNull();
        assertThat(result.kind()).isNull();
    }
}
