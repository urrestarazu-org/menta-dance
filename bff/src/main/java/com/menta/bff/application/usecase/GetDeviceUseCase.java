package com.menta.bff.application.usecase;

/**
 * Use case that reads one QR reader, for the confirmation pages of the administrator's devices screen (#372).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface GetDeviceUseCase {

    /**
     * Reads the device. A missing access token or an id that is not a UUID (it becomes a path segment) is refused
     * without calling the API. A failure never throws: it reads as the result that names it.
     *
     * @param accessToken caller's access token
     * @param deviceId    identifier of the device, as it came in the URL
     * @return the device, or how the lookup failed
     */
    DeviceResult execute(String accessToken, String deviceId);
}
