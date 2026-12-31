package com.menta.bff.infrastructure.adapter;

import com.menta.bff.application.dto.AttendanceCheckInKind;
import com.menta.bff.application.dto.AttendanceHistory;
import com.menta.bff.application.dto.AttendanceRecord;
import com.menta.bff.application.port.out.PhysicalAttendanceApiClient;
import com.menta.bff.infrastructure.config.VirtualApiProperties;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * WebClient adapter for {@code GET /api/v1/physical/attendance/me} (#366).
 *
 * <p>It shares the api:app WebClient and timeout of {@link PhysicalSessionsApiAdapter}, the other read of the
 * "Mis clases" page. Every failure (transport, timeout, non-2xx including the {@code 400 INVALID_REQUEST} of a bad
 * range, unusable body) collapses into {@link PhysicalAttendanceApiClient.ServiceUnavailableException}, because the
 * page degrades identically for all of them. The access token only travels in the {@code Authorization} header and
 * no {@code studentId} is ever sent: upstream takes the student from the token. Only the exception class name is
 * logged, never the request nor the response.
 * </p>
 *
 * <p>The range is sent as {@code from} and {@code to} query parameters, ISO-8601 UTC instants with {@code Z} (the
 * {@link Instant#toString()} form), as the upstream requires (ADR-0048), together with {@code includeAbsent=false}:
 * the page lists attended sessions only. An absence that still arrives is dropped.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer. Uses an explicit constructor because
 * {@code @Qualifier} cannot be carried by Lombok's {@code @RequiredArgsConstructor}.
 * </p>
 */
@Slf4j
@Component
public class PhysicalAttendanceApiAdapter implements PhysicalAttendanceApiClient {

    private static final String MY_ATTENDANCE_ENDPOINT = "/api/v1/physical/attendance/me";
    private static final String ABSENT_STATUS = "ABSENT";

    private final WebClient webClient;
    private final VirtualApiProperties properties;

    public PhysicalAttendanceApiAdapter(
            @Qualifier("virtualApiWebClient") WebClient webClient, VirtualApiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    @Override
    public AttendanceHistory findMyAttendance(String accessToken, Instant from, Instant to) {
        AttendanceWire wire;
        try {
            wire = webClient.get()
                    .uri(uri -> uri.path(MY_ATTENDANCE_ENDPOINT)
                            .queryParam("from", from.toString())
                            .queryParam("to", to.toString())
                            .queryParam("includeAbsent", false)
                            .build())
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .bodyToMono(AttendanceWire.class)
                    .timeout(properties.getTimeout())
                    .block();
        } catch (RuntimeException e) {
            log.warn("Physical attendance call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Physical attendance API unavailable", e);
        }
        if (wire == null || wire.sessions() == null) {
            throw new ServiceUnavailableException("Physical attendance API returned an unusable body");
        }
        List<AttendanceRecord> records = wire.sessions().stream()
                .filter(s -> s != null && s.scheduledAt() != null && !ABSENT_STATUS.equals(s.status()))
                .map(s -> new AttendanceRecord(s.scheduledAt(), s.courseName(), kindOf(s.kind())))
                .toList();
        return new AttendanceHistory(wire.attended() == null ? records.size() : wire.attended(), records);
    }

    /** Reads the upstream check-in origin; {@code null} or a value this BFF does not know reads as none. */
    private static AttendanceCheckInKind kindOf(String kind) {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case "QR" -> AttendanceCheckInKind.QR;
            case "MANUAL" -> AttendanceCheckInKind.MANUAL;
            default -> null;
        };
    }

    /** Wire shape of the response: only the fields the BFF shows are read. */
    private record AttendanceWire(Integer attended, List<SessionWire> sessions) {
    }

    private record SessionWire(Instant scheduledAt, String courseName, String status, String kind) {
    }
}
