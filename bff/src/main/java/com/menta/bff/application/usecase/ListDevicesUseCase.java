package com.menta.bff.application.usecase;

/**
 * Use case that lists the QR readers for the administrator's devices screen (#372).
 *
 * <p>Part of Clean Architecture application layer.
 * </p>
 */
public interface ListDevicesUseCase {

    /**
     * Lists every device. The API returns the whole fleet without paging and without a «last used» moment, so the
     * view has neither. A failure never throws: it reads as the unavailable view.
     *
     * @param accessToken caller's access token
     * @return the devices worded for the screen
     */
    DevicesListView execute(String accessToken);
}
