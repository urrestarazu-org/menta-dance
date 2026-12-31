package com.menta.bff.application.usecase;

/**
 * Use case that gives a QR reader a new secret, for the administrator's devices screen (#372). The previous secret
 * stops working; the API returns the new one once, and the result carries it for the screen to show once.
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface RotateDeviceSecretUseCase {

    /**
     * Rotates the secret. A missing access token or an id that is not a UUID is refused without calling the API. A
     * failure never throws: it reads as the result that names it.
     *
     * @param accessToken caller's access token
     * @param deviceId    identifier of the device, as it came in the URL
     * @return the device and its new secret, or how the attempt failed
     */
    DeviceResult execute(String accessToken, String deviceId);
}
