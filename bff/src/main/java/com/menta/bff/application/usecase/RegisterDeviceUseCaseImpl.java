package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.DeviceRegistration;
import com.menta.bff.application.dto.IssuedDeviceSecret;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.application.usecase.DeviceResult.Outcome;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link RegisterDeviceUseCase} (#372). The chosen expiry day is a day of the academy: the reader is
 * accepted until the last minute of it ({@code 23:59:59} in the display zone), sent to the API as a UTC instant. What
 * the data may look like is decided by the API; this class only refuses what can never be sent and translates the
 * port's failures into results. Neither the token nor the secret may reach a log.
 */
@RequiredArgsConstructor
public class RegisterDeviceUseCaseImpl implements RegisterDeviceUseCase {

    private static final LocalTime END_OF_DAY = LocalTime.of(23, 59, 59);

    private final PhysicalDeviceManagementApiClient deviceApiClient;
    private final ZoneId displayZone;
    private final Clock clock;

    @Override
    public DeviceResult execute(String accessToken, String name, String location, LocalDate expiresOn) {
        if (accessToken == null || accessToken.isBlank()) {
            return DeviceResult.of(Outcome.UNAVAILABLE);
        }
        String cleanName = strip(name);
        String cleanLocation = strip(location);
        if (cleanName.isEmpty() || cleanLocation.isEmpty()
                || cleanName.length() > MAX_NAME_LENGTH || cleanLocation.length() > MAX_LOCATION_LENGTH) {
            return DeviceResult.of(Outcome.INVALID);
        }
        Instant now = clock.instant();
        Instant expiresAt = expiresOn == null ? null : expiresOn.atTime(END_OF_DAY).atZone(displayZone).toInstant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            return DeviceResult.of(Outcome.EXPIRY_IN_PAST);
        }
        try {
            IssuedDeviceSecret issued = deviceApiClient.registerDevice(
                    accessToken, new DeviceRegistration(cleanName, cleanLocation, expiresAt));
            return DeviceResult.success(DeviceSupport.toRow(issued.device(), displayZone, now), issued.secret());
        } catch (PhysicalDeviceManagementApiClient.DeviceNotFoundException
                 | PhysicalDeviceManagementApiClient.DeviceRevokedException
                 | PhysicalDeviceManagementApiClient.InvalidRequestException
                 | PhysicalDeviceManagementApiClient.ServiceUnavailableException e) {
            return DeviceSupport.failure(e, "registration");
        }
    }

    private static String strip(String value) {
        return value == null ? "" : value.strip();
    }
}
