package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.DeviceStatus;
import java.time.Instant;

/**
 * One QR reader of the devices screen, worded for it (#372). It never holds the device's secret.
 *
 * @param id           identifier of the device, for the links of its actions
 * @param name         descriptive name
 * @param location     where the reader is installed
 * @param status       status as the API reports it
 * @param expired      whether an active reader is past its expiry, so the API no longer accepts it
 * @param expiresAt    expiry, for the machine-readable {@code <time>} attribute; {@code null} when it never expires
 * @param expiresLabel expiry in Spanish in the academy's zone, e.g. {@code "31 de diciembre de 2027, 23:59"};
 *                     {@code null} when it never expires
 */
public record DeviceRow(
        String id,
        String name,
        String location,
        DeviceStatus status,
        boolean expired,
        Instant expiresAt,
        String expiresLabel) {

    /** Whether the reader is revoked: it is shown as such and offers neither rotation nor revocation. */
    public boolean revoked() {
        return status == DeviceStatus.REVOKED;
    }

    /** Spanish label of the state the screen shows: revoked, expired or active. */
    public String statusLabel() {
        if (revoked()) {
            return DeviceStatus.REVOKED.getLabel();
        }
        return expired ? "Vencido" : DeviceStatus.ACTIVE.getLabel();
    }
}
