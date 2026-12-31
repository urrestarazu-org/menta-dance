package com.menta.bff.infrastructure.adapter;

import com.menta.bff.application.dto.DeviceRegistration;
import com.menta.bff.application.dto.DeviceStatus;
import com.menta.bff.application.dto.IssuedDeviceSecret;
import com.menta.bff.application.dto.ManagedDevice;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.infrastructure.config.VirtualApiProperties;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * WebClient adapter for the QR reader ("device") registry of the Physical API (#372): {@code GET} and {@code POST
 * /api/v1/admin/physical/devices}, {@code GET /{deviceId}}, {@code POST /{deviceId}/rotate-secret} and
 * {@code POST /{deviceId}/revoke}.
 *
 * <p>The calls send {@code Authorization: Bearer <token>}. The token only ever travels in that header: it is never put
 * in a log line or an exception message, and neither are identifiers, names, locations or any response, least of all
 * the raw secret that the registration and the rotation return once. A 400 becomes an
 * {@link PhysicalDeviceManagementApiClient.InvalidRequestException}; every other outcome that is not a usable answer
 * (401, 403, 429, 5xx, an unexpected status or code, an unreadable or incomplete body, a transport error, a timeout)
 * becomes a {@link PhysicalDeviceManagementApiClient.ServiceUnavailableException}, as the other authenticated adapters
 * do. The API makes the real authorization decision.
 * </p>
 *
 * <p>The only field read from an error body is the {@code code} of a 404 or 409, to tell the refusals the screen words
 * from any other; every other error body is released unread.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer. Uses an explicit constructor because {@code @Qualifier} cannot
 * be carried by Lombok's {@code @RequiredArgsConstructor}.
 * </p>
 */
@Slf4j
@Component
public class PhysicalDeviceManagementApiAdapter implements PhysicalDeviceManagementApiClient {

    private static final String DEVICES_ENDPOINT = "/api/v1/admin/physical/devices";
    private static final String DEVICE_ENDPOINT = DEVICES_ENDPOINT + "/{deviceId}";
    private static final String ROTATE_ENDPOINT = DEVICE_ENDPOINT + "/rotate-secret";
    private static final String REVOKE_ENDPOINT = DEVICE_ENDPOINT + "/revoke";
    private static final String NOT_FOUND_CODE = "DEVICE_NOT_FOUND";
    private static final String REVOKED_CODE = "DEVICE_REVOKED";
    private static final String ALREADY_REVOKED_CODE = "DEVICE_ALREADY_REVOKED";

    private final WebClient webClient;
    private final VirtualApiProperties properties;

    public PhysicalDeviceManagementApiAdapter(
            @Qualifier("virtualApiWebClient") WebClient webClient, VirtualApiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    @Override
    public List<ManagedDevice> listDevices(String accessToken) {
        return call("list devices", () -> webClient.get()
                .uri(DEVICES_ENDPOINT)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchangeToMono(response -> readOk(response, HttpStatus.OK, DevicesWire.class, null, null))
                .timeout(properties.getTimeout())
                .block(), PhysicalDeviceManagementApiAdapter::toDevices);
    }

    @Override
    public ManagedDevice getDevice(String accessToken, String deviceId) {
        return call("get device", () -> webClient.get()
                .uri(DEVICE_ENDPOINT, deviceId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchangeToMono(response -> readOk(response, HttpStatus.OK, DeviceWire.class, null, null))
                .timeout(properties.getTimeout())
                .block(), PhysicalDeviceManagementApiAdapter::toDevice);
    }

    @Override
    public IssuedDeviceSecret registerDevice(String accessToken, DeviceRegistration registration) {
        RegisterWire body = new RegisterWire(registration.name(), registration.location(),
                registration.expiresAt() == null ? null : registration.expiresAt().toString());
        return call("register device", () -> webClient.post()
                .uri(DEVICES_ENDPOINT)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchangeToMono(response -> readOk(response, HttpStatus.CREATED, SecretWire.class, null, null))
                .timeout(properties.getTimeout())
                .block(), PhysicalDeviceManagementApiAdapter::toIssued);
    }

    @Override
    public IssuedDeviceSecret rotateSecret(String accessToken, String deviceId) {
        return call("rotate device secret", () -> webClient.post()
                .uri(ROTATE_ENDPOINT, deviceId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchangeToMono(response -> readOk(response, HttpStatus.OK, SecretWire.class, REVOKED_CODE,
                        new DeviceRevokedException("Physical API: the device is revoked")))
                .timeout(properties.getTimeout())
                .block(), PhysicalDeviceManagementApiAdapter::toIssued);
    }

    @Override
    public ManagedDevice revokeDevice(String accessToken, String deviceId) {
        return call("revoke device", () -> webClient.post()
                .uri(REVOKE_ENDPOINT, deviceId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchangeToMono(response -> readOk(response, HttpStatus.OK, DeviceWire.class, ALREADY_REVOKED_CODE,
                        new DeviceRevokedException("Physical API: the device was already revoked")))
                .timeout(properties.getTimeout())
                .block(), PhysicalDeviceManagementApiAdapter::toDevice);
    }

    /**
     * Runs one call and maps its body. The typed failures pass through; anything else becomes unavailable, logged by
     * its class only: nothing from the request (headers, body) or the response (the secret) may reach a log.
     */
    private static <W, R> R call(String action, Supplier<W> exchange, Function<W, R> mapper) {
        try {
            return mapper.apply(exchange.get());
        } catch (DeviceNotFoundException | DeviceRevokedException | InvalidRequestException
                 | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Physical API {} call failed: {}", action, e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Physical API unavailable", e);
        }
    }

    /**
     * Only {@code expected} is success. A 404 is typed when its code is {@code DEVICE_NOT_FOUND}; a 409 is typed when
     * its code is {@code conflictCode} (none when {@code null}); a 400 is an invalid request. Every other error body
     * is released unread.
     */
    private static <T> Mono<T> readOk(
            ClientResponse response, HttpStatus expected, Class<T> type, String conflictCode,
            RuntimeException conflict) {
        int status = response.statusCode().value();
        if (status == expected.value()) {
            return response.bodyToMono(type);
        }
        if (status == HttpStatus.NOT_FOUND.value()) {
            return failWhenCodeIs(response, NOT_FOUND_CODE,
                    new DeviceNotFoundException("Physical API: the device does not exist"));
        }
        if (status == HttpStatus.CONFLICT.value() && conflictCode != null) {
            return failWhenCodeIs(response, conflictCode, conflict);
        }
        return response.releaseBody().then(Mono.error(status == HttpStatus.BAD_REQUEST.value()
                ? new InvalidRequestException("Physical API rejected the device request")
                : unavailable("answered " + status)));
    }

    /**
     * Fails with {@code typed} when the error body carries {@code expectedCode}, and as unavailable for any other
     * code, a body without one or no usable body. It reads nothing else of the body.
     */
    private static <T> Mono<T> failWhenCodeIs(ClientResponse response, String expectedCode, RuntimeException typed) {
        int status = response.statusCode().value();
        return response.bodyToMono(ProblemWire.class)
                .flatMap(problem -> Mono.<T>error(expectedCode.equals(problem.code())
                        ? typed
                        : unavailable("answered " + status)))
                .switchIfEmpty(Mono.error(unavailable("answered " + status + " without a body")));
    }

    private static List<ManagedDevice> toDevices(DevicesWire wire) {
        if (wire == null || wire.devices() == null) {
            throw unavailable("device list is incomplete");
        }
        return wire.devices().stream().map(PhysicalDeviceManagementApiAdapter::toDevice).toList();
    }

    private static ManagedDevice toDevice(DeviceWire wire) {
        if (wire == null || wire.id() == null || wire.id().isBlank() || wire.name() == null
                || wire.location() == null || wire.status() == null) {
            throw unavailable("device is incomplete");
        }
        return new ManagedDevice(wire.id(), wire.name(), wire.location(), wire.status(), wire.expiresAt());
    }

    /** The answer must carry a usable device and a non-blank secret. The secret never travels in the exception. */
    private static IssuedDeviceSecret toIssued(SecretWire wire) {
        if (wire == null || wire.secret() == null || wire.secret().isBlank()) {
            throw unavailable("device secret answer has no usable secret");
        }
        return new IssuedDeviceSecret(toDevice(wire.device()), wire.secret());
    }

    private static ServiceUnavailableException unavailable(String reason) {
        return new ServiceUnavailableException("Physical API unavailable: " + reason);
    }

    /** Wire shape of the list: the fleet under a {@code devices} key. */
    private record DevicesWire(List<DeviceWire> devices) {
    }

    /** Wire shape of one device: only the fields the BFF shows are read. */
    private record DeviceWire(String id, String name, String location, DeviceStatus status, Instant expiresAt) {
    }

    /** Request body of the registration, as {@code RegisterPhysicalDeviceRequest} names it. */
    private record RegisterWire(String name, String location, String expiresAt) {
    }

    /** Response of the registration and the rotation. Its {@code toString} never prints the secret. */
    private record SecretWire(DeviceWire device, String secret) {

        @Override
        public String toString() {
            return "SecretWire[device=" + device + ", secret=***]";
        }
    }

    /** The only field read from an error body. */
    private record ProblemWire(String code) {
    }
}
