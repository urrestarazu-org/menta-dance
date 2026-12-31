package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.DeviceStatus;
import com.menta.bff.application.dto.ManagedDevice;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.application.usecase.DeviceResult.Outcome;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;

/**
 * Shared wording of the QR readers screens (#372): how a device becomes a row. Dates come from the API in UTC and
 * are worded in the academy's display zone.
 */
@Slf4j
final class DeviceSupport {

    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", Locale.forLanguageTag("es-AR"));

    private DeviceSupport() {
    }

    /**
     * Words a device for the screen.
     *
     * @param device device as the API described it
     * @param zone   academy display zone
     * @param now    current instant, to tell an expired active reader
     * @return the row
     */
    static DeviceRow toRow(ManagedDevice device, ZoneId zone, Instant now) {
        Instant expiresAt = device.expiresAt();
        boolean expired = device.status() == DeviceStatus.ACTIVE && expiresAt != null && !expiresAt.isAfter(now);
        String expiresLabel = expiresAt == null ? null : EXPIRY_FORMAT.format(expiresAt.atZone(zone));
        return new DeviceRow(device.id(), device.name(), device.location(), device.status(), expired, expiresAt,
                expiresLabel);
    }

    /**
     * Translates a failure of the port into the result that names it. The refusals the API words for the screen are
     * not logged; an invalid request and an outage are logged by their class only: neither the token, the device nor
     * a secret may reach a log.
     *
     * @param failure what the port threw
     * @param action  what was attempted, for the log line
     * @return the result
     */
    static DeviceResult failure(RuntimeException failure, String action) {
        if (failure instanceof PhysicalDeviceManagementApiClient.DeviceNotFoundException) {
            return DeviceResult.of(Outcome.NOT_FOUND);
        }
        if (failure instanceof PhysicalDeviceManagementApiClient.DeviceRevokedException) {
            return DeviceResult.of(Outcome.REVOKED);
        }
        if (failure instanceof PhysicalDeviceManagementApiClient.InvalidRequestException) {
            log.warn("Device {} refused by the Physical API: {}", action, failure.getClass().getSimpleName());
            return DeviceResult.of(Outcome.INVALID);
        }
        log.warn("Device {} unavailable: {}", action, failure.getClass().getSimpleName());
        return DeviceResult.of(Outcome.UNAVAILABLE);
    }
}
