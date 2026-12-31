package com.menta.bff.application.usecase;

import java.util.List;

/**
 * View model of the administrator's QR readers list (#372). The API returns the whole fleet in one answer, so there is
 * no paging.
 *
 * @param rows        every device, in the API's order (empty when unavailable)
 * @param unavailable whether the devices could not be obtained
 */
public record DevicesListView(List<DeviceRow> rows, boolean unavailable) {

    /** The degraded view shown while the Physical API is down: there are no rows. */
    public static DevicesListView unavailableView() {
        return new DevicesListView(List.of(), true);
    }

    /** Whether the Physical API answered but no device is registered. */
    public boolean empty() {
        return !unavailable && rows.isEmpty();
    }
}
