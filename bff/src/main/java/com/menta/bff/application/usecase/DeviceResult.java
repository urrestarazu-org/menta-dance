package com.menta.bff.application.usecase;

/**
 * What came of an administrator's action on one QR reader (#372): reading it, registering it, rotating its secret or
 * revoking it. A failed attempt is a result, not an exception, so the screen can answer each outcome in its own words.
 *
 * @param outcome how the attempt ended
 * @param device  the device as it is after the call; only for {@link Outcome#SUCCESS}
 * @param secret  the raw secret; only for a successful registration or rotation. It is a credential, shown once:
 *                {@link #toString()} never prints it
 */
public record DeviceResult(Outcome outcome, DeviceRow device, String secret) {

    /** How the attempt ended. */
    public enum Outcome {
        /** The API did what was asked. */
        SUCCESS,
        /** The device does not exist. */
        NOT_FOUND,
        /** The device is revoked, so it can be neither revoked again nor rotated. */
        REVOKED,
        /** The data was refused, before or by the API. */
        INVALID,
        /** The expiry chosen for a new device is already past. */
        EXPIRY_IN_PAST,
        /** The API could not be reached or answered something unusable. */
        UNAVAILABLE
    }

    static DeviceResult of(Outcome outcome) {
        return new DeviceResult(outcome, null, null);
    }

    static DeviceResult success(DeviceRow device, String secret) {
        return new DeviceResult(Outcome.SUCCESS, device, secret);
    }

    /** Deliberately omits the secret. */
    @Override
    public String toString() {
        return "DeviceResult[outcome=" + outcome + ", device=" + (device == null ? null : device.id()) + "]";
    }
}
