package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.IssuedDeviceSecret;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.application.usecase.DeviceResult.Outcome;
import java.time.Clock;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link RotateDeviceSecretUseCase} (#372). Whether the device may get a new secret (it must exist
 * and not be revoked) is decided by the Physical API. Neither the token nor the secret may reach a log.
 */
@RequiredArgsConstructor
public class RotateDeviceSecretUseCaseImpl implements RotateDeviceSecretUseCase {

    private final PhysicalDeviceManagementApiClient deviceApiClient;
    private final ZoneId displayZone;
    private final Clock clock;

    @Override
    public DeviceResult execute(String accessToken, String deviceId) {
        if (accessToken == null || accessToken.isBlank()) {
            return DeviceResult.of(Outcome.UNAVAILABLE);
        }
        String id = UuidFormat.normalize(deviceId);
        if (id == null) {
            return DeviceResult.of(Outcome.INVALID);
        }
        try {
            IssuedDeviceSecret issued = deviceApiClient.rotateSecret(accessToken, id);
            return DeviceResult.success(
                    DeviceSupport.toRow(issued.device(), displayZone, clock.instant()), issued.secret());
        } catch (PhysicalDeviceManagementApiClient.DeviceNotFoundException
                 | PhysicalDeviceManagementApiClient.DeviceRevokedException
                 | PhysicalDeviceManagementApiClient.InvalidRequestException
                 | PhysicalDeviceManagementApiClient.ServiceUnavailableException e) {
            return DeviceSupport.failure(e, "secret rotation");
        }
    }
}
