package com.menta.bff.application.usecase;

import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link ListDevicesUseCase} (#372). Which devices exist, and in which order, is decided by the
 * Physical API; this class only words them in the academy's zone. A failed lookup is logged by its class only and
 * reads as an unavailable view.
 */
@Slf4j
@RequiredArgsConstructor
public class ListDevicesUseCaseImpl implements ListDevicesUseCase {

    private final PhysicalDeviceManagementApiClient deviceApiClient;
    private final ZoneId displayZone;
    private final Clock clock;

    @Override
    public DevicesListView execute(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            return DevicesListView.unavailableView();
        }
        try {
            Instant now = clock.instant();
            List<DeviceRow> rows = deviceApiClient.listDevices(accessToken).stream()
                    .map(device -> DeviceSupport.toRow(device, displayZone, now)).toList();
            return new DevicesListView(rows, false);
        } catch (PhysicalDeviceManagementApiClient.ServiceUnavailableException
                 | PhysicalDeviceManagementApiClient.InvalidRequestException e) {
            log.warn("Devices list unavailable, rendering the screen without it: {}", e.getClass().getSimpleName());
            return DevicesListView.unavailableView();
        }
    }
}
