package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.UserDetail;
import com.menta.bff.application.dto.UserHistoryEntry;
import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.dto.UserStatus;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.usecase.UserDetailView.Outcome;
import com.menta.bff.application.usecase.UserDetailView.PasswordActions;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("GetUserDetailUseCaseImpl")
class GetUserDetailUseCaseImplTest {

    private static final String TOKEN = "access-token";
    private static final String USER_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final Instant CREATED = Instant.parse("2026-10-01T02:30:00Z");
    private static final Instant WHEN = Instant.parse("2026-12-13T15:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    private AdminUsersApiClient client;
    private GetUserDetailUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        client = mock(AdminUsersApiClient.class);
        useCase = new GetUserDetailUseCaseImpl(client, ZONE);
    }

    private static UserDetail detail(UserStatus status, boolean demo, String first, String last,
            List<UserHistoryEntry> history) {
        return new UserDetail(USER_ID, "ada@example.com", first, last, UserRole.STUDENT, status, demo, false,
                CREATED, history);
    }

    private UserDetailView read(UserDetail detail) {
        when(client.getUser(TOKEN, USER_ID)).thenReturn(detail);
        return useCase.execute(TOKEN, " " + USER_ID.toUpperCase() + " ");
    }

    @Test
    @DisplayName("words the account: name, labels, the sign-up day in the academy's zone")
    void wordsTheAccount() {
        UserDetailView view = read(new UserDetail(USER_ID, "ada@example.com", " Ada ", "Lovelace",
                UserRole.INSTRUCTOR, UserStatus.PENDING_ACTIVATION, false, true, CREATED, List.of()));

        assertThat(view.outcome()).isEqualTo(Outcome.FOUND);
        assertThat(view.id()).isEqualTo(USER_ID);
        assertThat(view.email()).isEqualTo("ada@example.com");
        assertThat(view.displayName()).isEqualTo("Ada Lovelace");
        assertThat(view.role()).isEqualTo(UserRole.INSTRUCTOR);
        assertThat(view.status()).isEqualTo(UserStatus.PENDING_ACTIVATION);
        assertThat(view.mustSetPassword()).isTrue();
        assertThat(view.demo()).isFalse();
        // 02:30 UTC is still the day before in Buenos Aires.
        assertThat(view.createdDate()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(view.createdLabel()).isEqualTo("30 de septiembre de 2026");
        assertThat(view.history()).isEmpty();
        verify(client).getUser(TOKEN, USER_ID);
    }

    @Test
    @DisplayName("an account without a name is «Sin nombre»")
    void noName() {
        assertThat(read(detail(UserStatus.ACTIVE, false, null, " ", List.of())).displayName())
                .isEqualTo("Sin nombre");
    }

    static Stream<Arguments> passwordActions() {
        return Stream.of(
                Arguments.of(UserStatus.ACTIVE, false, PasswordActions.PASSWORD_RESET, true),
                Arguments.of(UserStatus.PENDING_ACTIVATION, false, PasswordActions.ACTIVATION, true),
                Arguments.of(UserStatus.ACTIVE, true, PasswordActions.NONE_DEMO, false),
                Arguments.of(UserStatus.PENDING_ACTIVATION, true, PasswordActions.NONE_DEMO, false),
                Arguments.of(UserStatus.INACTIVE, false, PasswordActions.NONE_STATUS, false),
                Arguments.of(UserStatus.SUSPENDED, false, PasswordActions.NONE_STATUS, false),
                Arguments.of(UserStatus.LOCKED, false, PasswordActions.NONE_STATUS, false));
    }

    @ParameterizedTest(name = "{0}, demo={1} offers {2}")
    @MethodSource("passwordActions")
    @DisplayName("the password actions follow the API's rules, so the page never offers a refusal")
    void passwordActionsFollowTheStatus(UserStatus status, boolean demo, PasswordActions actions,
            boolean available) {
        UserDetailView view = read(detail(status, demo, "Ada", "Lovelace", List.of()));

        assertThat(view.password()).isEqualTo(actions);
        assertThat(view.passwordActionsAvailable()).isEqualTo(available);
    }

    static Stream<Arguments> history() {
        return Stream.of(
                Arguments.of("ROLE_CHANGED", "STUDENT", "INSTRUCTOR", "Cambio de rol", "Alumno/a → Profesor/a"),
                Arguments.of("ROLE_CHANGED", "WIZARD", null, "Cambio de rol", "WIZARD → —"),
                Arguments.of("USER_CREATED", null, "RECEPTIONIST", "Alta de la cuenta", "Rol inicial: Recepcionista"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "EMAIL:PASSWORD_RESET", "Restablecimiento de contraseña",
                        "Por correo"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "LINK:PASSWORD_RESET", "Restablecimiento de contraseña",
                        "Con enlace"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "EMAIL:ACTIVATION", "Restablecimiento de contraseña",
                        "Por correo de activación"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "LINK:ACTIVATION", "Restablecimiento de contraseña",
                        "Con enlace de activación"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "SMS:ACTIVATION", "Restablecimiento de contraseña",
                        "SMS:ACTIVATION"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "LINK:OTHER", "Restablecimiento de contraseña",
                        "LINK:OTHER"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, "LINK", "Restablecimiento de contraseña", "LINK"),
                Arguments.of("PASSWORD_RESET_ISSUED", null, null, "Restablecimiento de contraseña", ""),
                Arguments.of("PROFILE_CHANGED", "Ada Lovelace", "Grace Hopper", "Cambio de nombre",
                        "Ada Lovelace → Grace Hopper"),
                Arguments.of("PROFILE_CHANGED", null, "Grace Hopper", "Cambio de nombre",
                        "Sin nombre → Grace Hopper"),
                Arguments.of("PROFILE_CHANGED", "Ada Lovelace", null, "Cambio de nombre", "Ada Lovelace → —"),
                Arguments.of("<b>EMAIL_CHANGED</b>", "old@example.com", "new@example.com", "<b>EMAIL_CHANGED</b>",
                        "old@example.com → new@example.com"),
                Arguments.of("SOMETHING", "before", null, "SOMETHING", "before"),
                Arguments.of("SOMETHING", null, "after", "SOMETHING", "after"),
                Arguments.of("SOMETHING", null, null, "SOMETHING", ""));
    }

    @ParameterizedTest(name = "[{index}] {0} {1} {2}")
    @MethodSource("history")
    @DisplayName("each change reads in Spanish; an action or value the BFF does not know is shown as the API wrote it")
    void historyIsWorded(String action, String previous, String next, String actionLabel, String detailLabel) {
        UserDetailView view = read(detail(UserStatus.ACTIVE, false, "Ada", "Lovelace",
                List.of(new UserHistoryEntry(action, previous, next, "root@example.com", WHEN))));

        assertThat(view.history()).containsExactly(new UserHistoryRow("2026-12-13T15:00:00Z",
                "13 de diciembre de 2026, 12:00", actionLabel, detailLabel, "root@example.com"));
    }

    @ParameterizedTest(name = "[{index}] first [{0}] last [{1}]")
    @CsvSource(value = {"' Ada ',Lovelace,Ada,Lovelace", "Ada,'  ',Ada,''", "null,null,'',''"}, nullValues = "null")
    @DisplayName("hands the trimmed first and last name to the edit form, empty when the account has none")
    void namesForTheEditForm(String first, String last, String expectedFirst, String expectedLast) {
        UserDetailView view = read(detail(UserStatus.ACTIVE, false, first, last, List.of()));

        assertThat(view.firstName()).isEqualTo(expectedFirst);
        assertThat(view.lastName()).isEqualTo(expectedLast);
    }

    @Test
    @DisplayName("an actor whose account is gone reads as a neutral label, and the order is kept")
    void unknownActor() {
        UserDetailView view = read(detail(UserStatus.ACTIVE, false, "Ada", "Lovelace", List.of(
                new UserHistoryEntry("ROLE_CHANGED", "STUDENT", "ADMIN", null, WHEN),
                new UserHistoryEntry("USER_CREATED", null, "STUDENT", "root@example.com", WHEN.minusSeconds(60)))));

        assertThat(view.history()).extracting(UserHistoryRow::actor)
                .containsExactly("Cuenta eliminada/desconocida", "root@example.com");
    }

    @ParameterizedTest(name = "id [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"nuevo", "not-a-uuid", "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5g", "../x"})
    @DisplayName("an id that is not a UUID is not found, and the API is not asked")
    void malformedIdIsNotFound(String id) {
        assertThat(useCase.execute(TOKEN, id).outcome()).isEqualTo(Outcome.NOT_FOUND);
        verifyNoInteractions(client);
    }

    @ParameterizedTest(name = "token [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("without an access token it is unavailable, and the API is not asked")
    void missingToken(String token) {
        assertThat(useCase.execute(token, USER_ID).outcome()).isEqualTo(Outcome.UNAVAILABLE);
        verifyNoInteractions(client);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new AdminUsersApiClient.UserNotFoundException("x"), Outcome.NOT_FOUND),
                Arguments.of(new AdminUsersApiClient.InvalidRequestException("x"), Outcome.UNAVAILABLE),
                Arguments.of(new AdminUsersApiClient.ServiceUnavailableException("x"), Outcome.UNAVAILABLE));
    }

    @ParameterizedTest(name = "{0} reads as {1}")
    @MethodSource("failures")
    @DisplayName("each failure of the port reads as the outcome that names it, with no account data")
    void failures(RuntimeException failure, Outcome outcome) {
        when(client.getUser(any(), any())).thenThrow(failure);

        UserDetailView view = useCase.execute(TOKEN, USER_ID);

        assertThat(view.outcome()).isEqualTo(outcome);
        assertThat(view.email()).isNull();
        assertThat(view.history()).isEmpty();
        assertThat(view.passwordActionsAvailable()).isFalse();
    }

    @Test
    @DisplayName("the detail keeps its own copy of the history")
    void detailCopiesTheHistory() {
        java.util.ArrayList<UserHistoryEntry> history = new java.util.ArrayList<>();
        UserDetail detail = detail(UserStatus.ACTIVE, false, null, null, history);
        history.add(new UserHistoryEntry("ROLE_CHANGED", null, null, null, WHEN));

        assertThat(detail.history()).isEmpty();
    }
}
