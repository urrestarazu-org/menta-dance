package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.application.usecase.DeviceResult.Outcome;
import java.time.Clock;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;

/**
 * Implementation of {@link RevokeDeviceUseCase} (#372). Whether the device may be revoked (it must exist and not be
 * revoked already) is decided by the Physical API. The token never reaches a log.
 */
@RequiredArgsConstructor
public class RevokeDeviceUseCaseImpl implements RevokeDeviceUseCase {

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
            return DeviceResult.success(
                    DeviceSupport.toRow(deviceApiClient.revokeDevice(accessToken, id), displayZone, clock.instant()),
                    null);
        } catch (PhysicalDeviceManagementApiClient.DeviceNotFoundException
                 | PhysicalDeviceManagementApiClient.DeviceRevokedException
                 | PhysicalDeviceManagementApiClient.InvalidRequestException
                 | PhysicalDeviceManagementApiClient.ServiceUnavailableException e) {
            return DeviceSupport.failure(e, "revocation");
        }
    }
}
