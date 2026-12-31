package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.AssignedSession;
import com.menta.bff.application.port.out.PhysicalSessionsApiClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetUpcomingClassesUseCase")
class GetUpcomingClassesUseCaseImplTest {

    private static final ZoneId ACADEMY_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final String TOKEN = "access-token-abc";
    private static final Instant NOW = Instant.parse("2026-11-12T15:30:00Z");
    private static final Instant TO = Instant.parse("2026-12-13T15:30:00Z");

    @Mock
    private PhysicalSessionsApiClient physicalSessionsApiClient;

    private GetUpcomingClassesUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new GetUpcomingClassesUseCaseImpl(
                physicalSessionsApiClient, Clock.fixed(NOW, ZoneOffset.UTC), ACADEMY_ZONE);
    }

    @Test
    @DisplayName("words date, time and class in the academy zone, soonest first")
    void wordsSessionsSoonestFirst() {
        when(physicalSessionsApiClient.findMySessions(TOKEN, NOW, TO)).thenReturn(List.of(
                new AssignedSession("s-2", "Bachata", Instant.parse("2026-11-18T01:30:00Z")),
                new AssignedSession("s-1", "Salsa en vivo", Instant.parse("2026-11-16T21:00:00Z"))));

        UpcomingClassesView view = useCase.execute(TOKEN);

        assertThat(view.unavailable()).isFalse();
        assertThat(view.empty()).isFalse();
        assertThat(view.rows()).containsExactly(
                new UpcomingClassesView.Row("lunes 16 de noviembre", "18:00", "Salsa en vivo"),
                new UpcomingClassesView.Row("martes 17 de noviembre", "22:30", "Bachata"));
    }

    @Test
    @DisplayName("asks for the confirmed sessions from now to 31 days ahead, as UTC instants")
    void asksForTheNext31Days() {
        when(physicalSessionsApiClient.findMySessions(TOKEN, NOW, TO)).thenReturn(List.of());

        useCase.execute(TOKEN);

        verify(physicalSessionsApiClient).findMySessions(TOKEN, NOW, TO);
    }

    @Test
    @DisplayName("no confirmed session is an empty, available section")
    void emptySection() {
        when(physicalSessionsApiClient.findMySessions(TOKEN, NOW, TO)).thenReturn(List.of());

        UpcomingClassesView view = useCase.execute(TOKEN);

        assertThat(view.rows()).isEmpty();
        assertThat(view.unavailable()).isFalse();
        assertThat(view.empty()).isTrue();
    }

    @Test
    @DisplayName("a session without a class name keeps a neutral label")
    void blankCourseName() {
        when(physicalSessionsApiClient.findMySessions(TOKEN, NOW, TO)).thenReturn(List.of(
                new AssignedSession("s-1", null, Instant.parse("2026-11-16T21:00:00Z")),
                new AssignedSession("s-2", " ", Instant.parse("2026-11-17T21:00:00Z"))));

        assertThat(useCase.execute(TOKEN).rows()).extracting(UpcomingClassesView.Row::courseName)
                .containsExactly("Clase", "Clase");
    }

    @Test
    @DisplayName("an unavailable lookup is flagged, never read as having no classes")
    void unavailableIsFlagged() {
        when(physicalSessionsApiClient.findMySessions(TOKEN, NOW, TO))
                .thenThrow(new PhysicalSessionsApiClient.ServiceUnavailableException("down"));

        UpcomingClassesView view = useCase.execute(TOKEN);

        assertThat(view.unavailable()).isTrue();
        assertThat(view.empty()).isFalse();
        assertThat(view.rows()).isEmpty();
    }

    @Test
    @DisplayName("without an access token nothing is requested and the section is unavailable")
    void withoutToken() {
        assertThat(useCase.execute(null).unavailable()).isTrue();
        assertThat(useCase.execute(" ").unavailable()).isTrue();

        verifyNoInteractions(physicalSessionsApiClient);
    }
}
