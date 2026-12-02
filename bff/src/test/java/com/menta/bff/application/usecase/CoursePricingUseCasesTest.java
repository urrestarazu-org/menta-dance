package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.dto.ManagedCourse;
import com.menta.bff.application.dto.ManagedCoursePricing;
import com.menta.bff.application.port.out.PhysicalCourseManagementApiClient;
import com.menta.bff.application.port.out.PhysicalCourseManagementApiClient.CourseManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException.Code;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.ServiceUnavailableException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("Course pricing use cases")
class CoursePricingUseCasesTest {

    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final String TOKEN = "access-token-abc";
    private static final String COURSE_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String OTHER_ID = "7a1b2c3d-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String PROFESSOR_ID = "0a1b2c3d-1d2a-4e3b-9c4d-5b6f7c8e9f00";
    /** Tuesday 22:00 in Buenos Aires. */
    private static final ManagedCourse COURSE = new ManagedCourse(COURSE_ID, "Salsa", "Nivel inicial", PROFESSOR_ID,
            "Ada Lovelace", DayOfWeek.WEDNESDAY, LocalTime.of(1, 0), 60, "BEGINNER", 15, "ACTIVE");
    /** 2026-11-18T01:00Z is Tuesday 17 at 22:00 in Buenos Aires. */
    private static final ManagedCoursePricing PRICING = new ManagedCoursePricing(COURSE_ID,
            new BigDecimal("25000.50"), "ARS", new BigDecimal("20.00"), 3, Instant.parse("2026-11-18T01:00:00Z"));

    @Mock
    private PhysicalCourseManagementApiClient courseClient;

    @Mock
    private PhysicalCoursePricingManagementApiClient pricingClient;

    @Nested
    @DisplayName("GetCoursePricingViewUseCase")
    class GetView {

        private GetCoursePricingViewUseCase useCase;

        @BeforeEach
        void setUp() {
            useCase = new GetCoursePricingViewUseCaseImpl(courseClient, pricingClient, ZONE);
        }

        @Test
        @DisplayName("shows the course and its published price, worded in the academy's zone")
        void published() {
            when(courseClient.listCourses(TOKEN)).thenReturn(List.of(COURSE));
            when(pricingClient.findPricing(TOKEN, COURSE_ID)).thenReturn(Optional.of(PRICING));

            CoursePricingView view = useCase.execute(TOKEN, " " + COURSE_ID.toUpperCase() + " ");

            assertThat(view.courseId()).isEqualTo(COURSE_ID);
            assertThat(view.courseTitle()).isEqualTo("Salsa");
            assertThat(view.professorName()).isEqualTo("Ada Lovelace");
            assertThat(view.scheduleLabel()).isEqualTo("Martes 22:00");
            assertThat(view.published()).isTrue();
            assertThat(view.monthlyPrice()).isEqualByComparingTo("25000.50");
            assertThat(view.monthlyPriceLabel()).contains("25.000,50");
            assertThat(view.currency()).isEqualTo("ARS");
            assertThat(view.individualSurchargePercent()).isEqualByComparingTo("20");
            assertThat(view.version()).isEqualTo(3);
            assertThat(view.updatedAtLabel()).isEqualTo("martes 17 de noviembre a las 22:00");
        }

        @Test
        @DisplayName("a course without a published price is shown as such, with nothing to prefill")
        void notPublished() {
            when(courseClient.listCourses(TOKEN)).thenReturn(List.of(COURSE));
            when(pricingClient.findPricing(TOKEN, COURSE_ID)).thenReturn(Optional.empty());

            CoursePricingView view = useCase.execute(TOKEN, COURSE_ID);

            assertThat(view.courseTitle()).isEqualTo("Salsa");
            assertThat(view.published()).isFalse();
            assertThat(view.monthlyPrice()).isNull();
            assertThat(view.monthlyPriceLabel()).isNull();
            assertThat(view.individualSurchargePercent()).isNull();
            assertThat(view.version()).isNull();
            assertThat(view.updatedAtLabel()).isNull();
        }

        @Test
        @DisplayName("a course the caller does not manage is not found, and its price is never asked for")
        void foreignCourse() {
            when(courseClient.listCourses(TOKEN)).thenReturn(List.of(COURSE));

            assertThatThrownBy(() -> useCase.execute(TOKEN, OTHER_ID)).isInstanceOfSatisfying(
                    PricingManagementException.class, e -> assertThat(e.getCode()).isEqualTo(Code.COURSE_NOT_FOUND));
            verifyNoInteractions(pricingClient);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  ", "not-a-uuid"})
        @DisplayName("an id that is not a UUID is a course that does not exist, without calling any API")
        void invalidId(String id) {
            assertThatThrownBy(() -> useCase.execute(TOKEN, id)).isInstanceOfSatisfying(
                    PricingManagementException.class, e -> assertThat(e.getCode()).isEqualTo(Code.COURSE_NOT_FOUND));
            verifyNoInteractions(courseClient, pricingClient);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("a missing access token is unavailable, without calling any API")
        void missingToken(String token) {
            assertThatThrownBy(() -> useCase.execute(token, COURSE_ID))
                    .isInstanceOf(ServiceUnavailableException.class);
            verifyNoInteractions(courseClient, pricingClient);
        }

        @Test
        @DisplayName("a refusal of the Physical API is worded as the pricing refusal it means")
        void courseRefusals() {
            doThrow(new CourseManagementException(CourseManagementException.Code.COURSE_NOT_OWNED))
                    .when(courseClient).listCourses(TOKEN);
            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID)).isInstanceOfSatisfying(
                    PricingManagementException.class, e -> assertThat(e.getCode()).isEqualTo(Code.COURSE_NOT_OWNED));

            doThrow(new CourseManagementException(CourseManagementException.Code.COURSE_NOT_FOUND))
                    .when(courseClient).listCourses(TOKEN);
            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID)).isInstanceOfSatisfying(
                    PricingManagementException.class, e -> assertThat(e.getCode()).isEqualTo(Code.COURSE_NOT_FOUND));

            doThrow(new CourseManagementException(CourseManagementException.Code.INVALID_REQUEST))
                    .when(courseClient).listCourses(TOKEN);
            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID))
                    .isInstanceOf(ServiceUnavailableException.class);
        }

        @Test
        @DisplayName("the Physical API being unavailable is unavailable")
        void courseUnavailable() {
            when(courseClient.listCourses(TOKEN)).thenThrow(
                    new PhysicalCourseManagementApiClient.ServiceUnavailableException("down"));

            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID))
                    .isInstanceOf(ServiceUnavailableException.class);
            verifyNoInteractions(pricingClient);
        }

        @Test
        @DisplayName("the failures of the Billing API reach the caller as they are")
        void pricingFailures() {
            when(courseClient.listCourses(TOKEN)).thenReturn(List.of(COURSE));
            when(pricingClient.findPricing(TOKEN, COURSE_ID))
                    .thenThrow(new PricingManagementException(Code.COURSE_NOT_FOUND));
            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID))
                    .isInstanceOf(PricingManagementException.class);

            doThrow(new ServiceUnavailableException("down")).when(pricingClient).findPricing(TOKEN, COURSE_ID);
            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID))
                    .isInstanceOf(ServiceUnavailableException.class);
        }
    }

    @Nested
    @DisplayName("UpdateCoursePricingUseCase")
    class Update {

        private UpdateCoursePricingUseCase useCase;

        @BeforeEach
        void setUp() {
            useCase = new UpdateCoursePricingUseCaseImpl(pricingClient);
        }

        private CoursePricingChange change(String price, String surcharge, String reason) {
            return new CoursePricingChange(price == null ? null : new BigDecimal(price),
                    surcharge == null ? null : new BigDecimal(surcharge), reason);
        }

        private void assertRefused(Code code, Runnable call) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(
                    PricingManagementException.class, e -> assertThat(e.getCode()).isEqualTo(code));
            verifyNoInteractions(pricingClient);
        }

        @Test
        @DisplayName("publishes with the normalized id and the trimmed reason, and returns the new price")
        void updates() {
            CoursePricingChange sent = change("25000.50", "20", "Ajuste de noviembre");
            when(pricingClient.updatePricing(TOKEN, COURSE_ID, sent)).thenReturn(PRICING);

            ManagedCoursePricing updated = useCase.execute(TOKEN, " " + COURSE_ID.toUpperCase(),
                    change("25000.50", "20", "  Ajuste de noviembre \n"));

            assertThat(updated).isEqualTo(PRICING);
            verify(pricingClient).updatePricing(TOKEN, COURSE_ID, sent);
        }

        @Test
        @DisplayName("a price of zero goes through; the surcharge rule (> 0) is the API's, whose refusal reaches "
                + "the caller")
        void surchargeIsTheApisDecision() {
            CoursePricingChange sent = change("0", "0", "Gratis");
            when(pricingClient.updatePricing(TOKEN, COURSE_ID, sent))
                    .thenThrow(new PricingManagementException(Code.INVALID_SURCHARGE));

            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID, sent)).isInstanceOfSatisfying(
                    PricingManagementException.class, e -> assertThat(e.getCode()).isEqualTo(Code.INVALID_SURCHARGE));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n\t"})
        @DisplayName("a missing or blank reason is an INVALID_REQUEST, without calling the API")
        void blankReason(String reason) {
            assertRefused(Code.INVALID_REQUEST, () -> useCase.execute(TOKEN, COURSE_ID, change("100", "10", reason)));
        }

        @Test
        @DisplayName("a reason of 500 characters (trimmed) goes through, one of 501 is an INVALID_REQUEST")
        void reasonLimit() {
            when(pricingClient.updatePricing(TOKEN, COURSE_ID, change("100", "10", "x".repeat(500))))
                    .thenReturn(PRICING);
            useCase.execute(TOKEN, COURSE_ID, change("100", "10", "  " + "x".repeat(500) + "  "));

            assertThatThrownBy(() -> useCase.execute(TOKEN, COURSE_ID, change("100", "10", "x".repeat(501))))
                    .isInstanceOfSatisfying(PricingManagementException.class,
                            e -> assertThat(e.getCode()).isEqualTo(Code.INVALID_REQUEST));
        }

        @Test
        @DisplayName("a missing change, a missing or negative price and a missing surcharge are INVALID_REQUEST")
        void invalidAmounts() {
            assertRefused(Code.INVALID_REQUEST, () -> useCase.execute(TOKEN, COURSE_ID, null));
            assertRefused(Code.INVALID_REQUEST, () -> useCase.execute(TOKEN, COURSE_ID, change(null, "10", "Motivo")));
            assertRefused(Code.INVALID_REQUEST, () -> useCase.execute(TOKEN, COURSE_ID, change("-1", "10", "Motivo")));
            assertRefused(Code.INVALID_REQUEST, () -> useCase.execute(TOKEN, COURSE_ID, change("100", null, "Motivo")));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  ", "not-a-uuid"})
        @DisplayName("an id that is not a UUID is a course that does not exist, without calling the API")
        void invalidId(String id) {
            assertRefused(Code.COURSE_NOT_FOUND, () -> useCase.execute(TOKEN, id, change("100", "10", "Motivo")));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("a missing access token is unavailable, without calling the API")
        void missingToken(String token) {
            assertThatThrownBy(() -> useCase.execute(token, COURSE_ID, change("100", "10", "Motivo")))
                    .isInstanceOf(ServiceUnavailableException.class);
            verifyNoInteractions(pricingClient);
        }
    }

    @ParameterizedTest
    @EnumSource(Code.class)
    @DisplayName("every refusal code keeps its code in the exception and a message without data")
    void exceptionCarriesItsCode(Code code) {
        PricingManagementException exception = new PricingManagementException(code);

        assertThat(exception.getCode()).isEqualTo(code);
        assertThat(exception.getMessage()).contains(code.name());
    }
}
