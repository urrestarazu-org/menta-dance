package com.menta.bff.application.usecase;

import java.time.LocalDate;

/**
 * Use case that registers a QR reader for the administrator's devices screen (#372). The API answers with the
 * reader's secret, which it never returns again: the result carries it for the screen to show once.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface RegisterDeviceUseCase {

    /** Longest name the API accepts. */
    int MAX_NAME_LENGTH = 120;

    /** Longest location the API accepts. */
    int MAX_LOCATION_LENGTH = 160;

    /**
     * Registers the device. Anything that can never be sent is refused without calling the API: a missing access
     * token, a blank or too long name or location, and an expiry day that is already over. A failure never throws:
     * it reads as the result that names it.
     *
     * @param accessToken caller's access token
     * @param name        descriptive name, as submitted
     * @param location    where the reader is installed, as submitted
     * @param expiresOn   last day the reader is accepted, in the academy's zone, or {@code null} when it never expires
     * @return the new device and its secret, or how the attempt failed
     */
    DeviceResult execute(String accessToken, String name, String location, LocalDate expiresOn);
}
