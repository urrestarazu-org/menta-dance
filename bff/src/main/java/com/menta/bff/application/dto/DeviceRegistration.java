package com.menta.bff.application.dto;

import java.time.Instant;

/**
 * Data of a QR reader an administrator registers (#372), already trimmed and validated by the use case.
 *
 * @param name      descriptive name, at most 120 characters
 * @param location  where the reader is installed, at most 160 characters
 * @param expiresAt when the reader stops being accepted, or {@code null} when it never expires
 */
public record DeviceRegistration(String name, String location, Instant expiresAt) {
}
