package com.menta.bff.application.usecase;

/**
 * Use case that revokes a QR reader for good, for the administrator's devices screen (#372).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface RevokeDeviceUseCase {

    /**
     * Revokes the device. A missing access token or an id that is not a UUID is refused without calling the API. A
     * failure never throws: it reads as the result that names it.
     *
     * @param accessToken caller's access token
     * @param deviceId    identifier of the device, as submitted
     * @return the revoked device, or how the attempt failed
     */
    DeviceResult execute(String accessToken, String deviceId);
}
