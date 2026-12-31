package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * A QR reader ("device") as the Physical API's administrator endpoints describe it (#372). It never holds the
 * device's secret: the API only returns it, once, next to the device ({@link IssuedDeviceSecret}).
 *
 * @param id        identifier of the device (a UUID)
 * @param name      descriptive name, e.g. {@code "Recepción - entrada"}
 * @param location  where the reader is installed
 * @param status    whether the reader is active or revoked
 * @param expiresAt when the reader stops being accepted, or {@code null} when it never expires
 */
public record ManagedDevice(String id, String name, String location, DeviceStatus status, Instant expiresAt) {
}
