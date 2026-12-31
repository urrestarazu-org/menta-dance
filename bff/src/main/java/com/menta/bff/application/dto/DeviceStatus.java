package com.menta.bff.application.dto;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Status of a QR reader ("device") of the Physical API ({@code DeviceStatus} of the device registry), with the
 * Spanish label the management screens show (#372).
 */
@Getter
@RequiredArgsConstructor
public enum DeviceStatus {
    ACTIVE("Activo"),
    REVOKED("Revocado");

    private final String label;
}
