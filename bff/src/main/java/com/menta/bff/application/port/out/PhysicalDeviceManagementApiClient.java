package com.menta.bff.application.port.out;

import com.menta.bff.application.dto.DeviceRegistration;
import com.menta.bff.application.dto.IssuedDeviceSecret;
import com.menta.bff.application.dto.ManagedDevice;
import java.util.List;

/**
 * Port for the administrator's QR reader ("device") endpoints of the Physical API
 * ({@code /api/v1/admin/physical/devices}, #372, US-PHYSICAL-007): the list ({@code GET}), one device
 * ({@code GET /{deviceId}}), the registration ({@code POST}), the secret rotation
 * ({@code POST /{deviceId}/rotate-secret}) and the revocation ({@code POST /{deviceId}/revoke}).
 *
 * <p>The list is the whole fleet in one answer: the API neither paginates it nor records when a reader was last used,
 * so the management screen shows every device on one page and has no «último uso» column. Both are decisions of the
 * API's contract, not of this port.
 * </p>
 *
 * <p>The calls are authenticated with the administrator's access token, which only ever travels in the
 * {@code Authorization} header: it is never logged nor put in an exception message. Neither is the raw secret that
 * the registration and the rotation return exactly once, nor any response body.
 * </p>
 */
public interface PhysicalDeviceManagementApiClient {

    /**
     * Lists every device, in the API's order ({@code GET /api/v1/admin/physical/devices}).
     *
     * @param accessToken caller's access token
     * @return every device; empty when none is registered
     * @throws InvalidRequestException     if the upstream rejects the request (400)
     * @throws ServiceUnavailableException for any other failure: timeout, transport error, 401, 403, 429, 5xx, an
     *                                     unexpected status or an unusable body
     */
    List<ManagedDevice> listDevices(String accessToken);

    /**
     * Reads one device ({@code GET /api/v1/admin/physical/devices/{deviceId}}). The identifier travels as one encoded
     * path segment.
     *
     * @param accessToken caller's access token
     * @param deviceId    identifier of the device, already validated as a UUID by the caller
     * @return the device
     * @throws DeviceNotFoundException     if the device does not exist (404 {@code DEVICE_NOT_FOUND})
     * @throws InvalidRequestException     if the upstream rejects the request (400)
     * @throws ServiceUnavailableException for any other failure, including any other 404
     */
    ManagedDevice getDevice(String accessToken, String deviceId);

    /**
     * Registers a device ({@code POST /api/v1/admin/physical/devices}). The answer carries the device's raw secret,
     * which the API never returns again. Each call registers another device, so it is not repeated on failure.
     *
     * @param accessToken  caller's access token
     * @param registration name, location and optional expiry of the device
     * @return the new device and its secret
     * @throws InvalidRequestException     if the upstream rejects the data (400)
     * @throws ServiceUnavailableException for any other failure, any status but 201, or an answer without a usable
     *                                     device or secret
     */
    IssuedDeviceSecret registerDevice(String accessToken, DeviceRegistration registration);

    /**
     * Gives a device a new secret ({@code POST /api/v1/admin/physical/devices/{deviceId}/rotate-secret}); the previous
     * one stops working. The answer carries the new raw secret, which the API never returns again. The identifier
     * travels as one encoded path segment. Each call issues another secret, so it is not repeated on failure.
     *
     * @param accessToken caller's access token
     * @param deviceId    identifier of the device, already validated as a UUID by the caller
     * @return the device and its new secret
     * @throws DeviceNotFoundException     if the device does not exist (404 {@code DEVICE_NOT_FOUND})
     * @throws DeviceRevokedException      if the device is revoked (409 {@code DEVICE_REVOKED})
     * @throws InvalidRequestException     if the upstream rejects the request (400)
     * @throws ServiceUnavailableException for any other failure, any other 404 or 409, any status but 200, or an
     *                                     answer without a usable device or secret
     */
    IssuedDeviceSecret rotateSecret(String accessToken, String deviceId);

    /**
     * Revokes a device for good ({@code POST /api/v1/admin/physical/devices/{deviceId}/revoke}): the reader is no
     * longer accepted and its secret cannot be rotated. The identifier travels as one encoded path segment.
     *
     * @param accessToken caller's access token
     * @param deviceId    identifier of the device, already validated as a UUID by the caller
     * @return the device as it is after the call
     * @throws DeviceNotFoundException     if the device does not exist (404 {@code DEVICE_NOT_FOUND})
     * @throws DeviceRevokedException      if the device was already revoked (409 {@code DEVICE_ALREADY_REVOKED})
     * @throws InvalidRequestException     if the upstream rejects the request (400)
     * @throws ServiceUnavailableException for any other failure, any other 404 or 409, any status but 200, or an
     *                                     answer without a usable device
     */
    ManagedDevice revokeDevice(String accessToken, String deviceId);

    /** The device does not exist (404 {@code DEVICE_NOT_FOUND}). Its message is for logs only. */
    class DeviceNotFoundException extends RuntimeException {
        public DeviceNotFoundException(String message) {
            super(message);
        }
    }

    /**
     * The device is revoked: a revocation answers {@code 409 DEVICE_ALREADY_REVOKED} and a rotation
     * {@code 409 DEVICE_REVOKED}. Its message is for logs only.
     */
    class DeviceRevokedException extends RuntimeException {
        public DeviceRevokedException(String message) {
            super(message);
        }
    }

    /** The upstream rejected the request as invalid (400). Its message is for logs only. */
    class InvalidRequestException extends RuntimeException {
        public InvalidRequestException(String message) {
            super(message);
        }
    }

    /** The devices could not be obtained or changed. Its message is for logs only. */
    class ServiceUnavailableException extends RuntimeException {
        public ServiceUnavailableException(String message) {
            super(message);
        }

        public ServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
