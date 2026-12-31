package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.AttendanceCheckInKind;
import com.menta.bff.application.dto.AttendanceHistory;
import com.menta.bff.application.dto.AttendanceRecord;
import com.menta.bff.application.port.out.PhysicalAttendanceApiClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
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
@DisplayName("GetAttendanceHistoryUseCase")
class GetAttendanceHistoryUseCaseImplTest {

    private static final ZoneId ACADEMY_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final String TOKEN = "access-token-abc";
    /** 2026-12-01 01:00 UTC is still November 30th, 22:00, in Buenos Aires. */
    private static final Instant NOW = Instant.parse("2026-12-01T01:00:00Z");
    private static final Instant NOVEMBER_FROM = Instant.parse("2026-11-01T03:00:00Z");
    private static final Instant NOVEMBER_TO = Instant.parse("2026-12-01T03:00:00Z");

    @Mock
    private PhysicalAttendanceApiClient physicalAttendanceApiClient;

    private GetAttendanceHistoryUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new GetAttendanceHistoryUseCaseImpl(
                physicalAttendanceApiClient, Clock.fixed(NOW, ZoneOffset.UTC), ACADEMY_ZONE);
    }

    @Test
    @DisplayName("the default month is the current one in the academy zone, sent as a UTC range")
    void defaultMonthIsTheCurrentOneInTheAcademyZone() {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO))
                .thenReturn(new AttendanceHistory(0, List.of()));

        AttendanceHistoryView view = useCase.execute(TOKEN, null);

        assertThat(view.selectedMonth()).isEqualTo("2026-11");
        assertThat(view.monthLabel()).isEqualTo("noviembre de 2026");
        verify(physicalAttendanceApiClient).findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO);
    }

    @Test
    @DisplayName("offers the last 12 months, the current one first, labelled in Spanish")
    void offersTheLastTwelveMonths() {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO))
                .thenReturn(new AttendanceHistory(0, List.of()));

        AttendanceHistoryView view = useCase.execute(TOKEN, null);

        assertThat(view.monthOptions()).hasSize(12);
        assertThat(view.monthOptions().keySet()).startsWith("2026-11", "2026-10").endsWith("2025-12");
        assertThat(view.monthOptions()).containsEntry("2026-11", "Noviembre de 2026")
                .containsEntry("2025-12", "Diciembre de 2025");
    }

    @Test
    @DisplayName("a chosen month inside the window is asked from its first local midnight to the next month's")
    void chosenMonth() {
        Instant from = Instant.parse("2026-02-01T03:00:00Z");
        Instant to = Instant.parse("2026-03-01T03:00:00Z");
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, from, to))
                .thenReturn(new AttendanceHistory(0, List.of()));

        AttendanceHistoryView view = useCase.execute(TOKEN, "2026-02");

        assertThat(view.selectedMonth()).isEqualTo("2026-02");
        assertThat(view.monthLabel()).isEqualTo("febrero de 2026");
        verify(physicalAttendanceApiClient).findMyAttendance(TOKEN, from, to);
    }

    @Test
    @DisplayName("the oldest offered month is accepted")
    void oldestOfferedMonth() {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN,
                Instant.parse("2025-12-01T03:00:00Z"), Instant.parse("2026-01-01T03:00:00Z")))
                .thenReturn(new AttendanceHistory(0, List.of()));

        assertThat(useCase.execute(TOKEN, "2025-12").selectedMonth()).isEqualTo("2025-12");
    }

    @ParameterizedTest(name = "\"{0}\" falls back to the current month")
    @NullAndEmptySource
    @ValueSource(strings = {"2026-12", "2027-01", "2025-11", "2020-01", "2026-13", "noviembre", "2026-1",
        "2026-11-01", " 2026-11", "2026-11,2026-10"})
    @DisplayName("an invalid, future or out-of-window month falls back to the current one")
    void invalidMonthFallsBack(String requested) {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO))
                .thenReturn(new AttendanceHistory(0, List.of()));

        assertThat(useCase.execute(TOKEN, requested).selectedMonth()).isEqualTo("2026-11");
        verify(physicalAttendanceApiClient).findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO);
    }

    @Test
    @DisplayName("in a zone with daylight saving time each end of the month keeps its own offset")
    void monthAcrossDaylightSavingChange() {
        GetAttendanceHistoryUseCase madrid = new GetAttendanceHistoryUseCaseImpl(physicalAttendanceApiClient,
                Clock.fixed(Instant.parse("2026-04-15T10:00:00Z"), ZoneOffset.UTC), ZoneId.of("Europe/Madrid"));
        // Madrid moves from +01:00 to +02:00 on 2026-03-29, so March is 31 days minus one hour long.
        Instant from = Instant.parse("2026-02-28T23:00:00Z");
        Instant to = Instant.parse("2026-03-31T22:00:00Z");
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, from, to))
                .thenReturn(new AttendanceHistory(0, List.of()));

        madrid.execute(TOKEN, "2026-03");

        verify(physicalAttendanceApiClient).findMyAttendance(TOKEN, from, to);
    }

    @Test
    @DisplayName("words each attendance in the academy zone, oldest first, with how the check-in was made")
    void wordsAttendances() {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO))
                .thenReturn(new AttendanceHistory(3, List.of(
                        new AttendanceRecord(Instant.parse("2026-11-18T01:30:00Z"), "Bachata",
                                AttendanceCheckInKind.MANUAL),
                        new AttendanceRecord(Instant.parse("2026-11-02T21:00:00Z"), "Salsa en vivo",
                                AttendanceCheckInKind.QR),
                        new AttendanceRecord(Instant.parse("2026-11-20T21:00:00Z"), null, null))));

        AttendanceHistoryView view = useCase.execute(TOKEN, null);

        assertThat(view.unavailable()).isFalse();
        assertThat(view.empty()).isFalse();
        assertThat(view.rows()).containsExactly(
                new AttendanceHistoryView.Row("lunes 2 de noviembre", "18:00", "Salsa en vivo", "QR"),
                new AttendanceHistoryView.Row("martes 17 de noviembre", "22:30", "Bachata", "Manual"),
                new AttendanceHistoryView.Row("viernes 20 de noviembre", "18:00", "Clase", "—"));
        assertThat(view.attendedLabel()).isEqualTo("Asististe a 3 clases en noviembre de 2026.");
    }

    @Test
    @DisplayName("a single attendance is worded in the singular")
    void singleAttendance() {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO))
                .thenReturn(new AttendanceHistory(1, List.of(new AttendanceRecord(
                        Instant.parse("2026-11-02T21:00:00Z"), "Salsa", AttendanceCheckInKind.QR))));

        assertThat(useCase.execute(TOKEN, null).attendedLabel())
                .isEqualTo("Asististe a 1 clase en noviembre de 2026.");
    }

    @Test
    @DisplayName("a month without attendance is an empty, available section with no total")
    void emptyMonth() {
        when(physicalAttendanceApiClient.findMyAttendance(TOKEN, NOVEMBER_FROM, NOVEMBER_TO))
                .thenReturn(new AttendanceHistory(0, List.of()));

        AttendanceHistoryView view = useCase.execute(TOKEN, null);

        assertThat(view.empty()).isTrue();
        assertThat(view.unavailable()).isFalse();
        assertThat(view.attendedLabel()).isNull();
        assertThat(view.emptyMessage()).isEqualTo("No registramos asistencias en noviembre de 2026.");
    }

    @Test
    @DisplayName("an unavailable lookup is flagged and keeps the month selector")
    void unavailableIsFlagged() {
        when(physicalAttendanceApiClient.findMyAttendance(anyString(), any(), any()))
                .thenThrow(new PhysicalAttendanceApiClient.ServiceUnavailableException("down"));

        AttendanceHistoryView view = useCase.execute(TOKEN, "2026-10");

        assertThat(view.unavailable()).isTrue();
        assertThat(view.empty()).isFalse();
        assertThat(view.rows()).isEmpty();
        assertThat(view.attendedLabel()).isNull();
        assertThat(view.selectedMonth()).isEqualTo("2026-10");
        assertThat(view.monthOptions()).hasSize(12);
    }

    @Test
    @DisplayName("without an access token nothing is requested and the section is unavailable")
    void withoutToken() {
        assertThat(useCase.execute(null, null).unavailable()).isTrue();
        assertThat(useCase.execute(" ", "2026-10").unavailable()).isTrue();

        verifyNoInteractions(physicalAttendanceApiClient);
    }
}
