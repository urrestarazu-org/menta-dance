package com.menta.bff.application.dto;

/**
 * What the Physical API returns when it registers a QR reader or rotates its secret (#372): the device and its raw
 * secret, which the API hands out exactly once.
 *
 * <p>SECURITY: the secret is a credential. {@link #toString()} never prints it, and it must never reach a log, an
 * exception message, the HTTP session, a flash attribute or a URL.
 * </p>
 *
 * @param device the device the secret belongs to
 * @param secret the raw secret, shown once to the administrator
 */
public record IssuedDeviceSecret(ManagedDevice device, String secret) {

    /** Deliberately omits the secret. */
    @Override
    public String toString() {
        return "IssuedDeviceSecret[device=" + device + ", secret=***]";
    }
}
