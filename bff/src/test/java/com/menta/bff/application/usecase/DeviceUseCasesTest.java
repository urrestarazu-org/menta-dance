package com.menta.bff.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.bff.application.dto.DeviceRegistration;
import com.menta.bff.application.dto.DeviceStatus;
import com.menta.bff.application.dto.IssuedDeviceSecret;
import com.menta.bff.application.dto.ManagedDevice;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient.DeviceNotFoundException;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient.DeviceRevokedException;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient.InvalidRequestException;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient.ServiceUnavailableException;
import com.menta.bff.application.usecase.DeviceResult.Outcome;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Unit tests of the QR readers use cases (#372): what they send, how they word a device and how they fail. */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Device use cases")
class DeviceUseCasesTest {

    private static final String TOKEN = "access-token-abc";
    private static final String DEVICE_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String SECRET = "raw-device-secret-value";
    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final Instant NOW = Instant.parse("2026-12-31T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private PhysicalDeviceManagementApiClient client;

    @BeforeEach
    void setUp() {
        client = mock(PhysicalDeviceManagementApiClient.class);
    }

    private static ManagedDevice device(DeviceStatus status, Instant expiresAt) {
        return new ManagedDevice(DEVICE_ID, "Recepción - entrada", "Planta baja", status, expiresAt);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new DeviceNotFoundException("x"), Outcome.NOT_FOUND),
                Arguments.of(new DeviceRevokedException("x"), Outcome.REVOKED),
                Arguments.of(new InvalidRequestException("x"), Outcome.INVALID),
                Arguments.of(new ServiceUnavailableException("x"), Outcome.UNAVAILABLE));
    }

    @Nested
    @DisplayName("ListDevicesUseCaseImpl")
    class ListDevices {

        private ListDevicesUseCaseImpl useCase;

        @BeforeEach
        void setUp() {
            useCase = new ListDevicesUseCaseImpl(client, ZONE, CLOCK);
        }

        @Test
        @DisplayName("words each device in the academy's zone and tells an expired active one")
        void wordsTheDevices() {
            when(client.listDevices(TOKEN)).thenReturn(List.of(
                    device(DeviceStatus.ACTIVE, Instant.parse("2028-01-01T02:59:59Z")),
                    device(DeviceStatus.ACTIVE, Instant.parse("2026-12-30T12:00:00Z")),
                    device(DeviceStatus.REVOKED, Instant.parse("2026-12-30T12:00:00Z")),
                    device(DeviceStatus.ACTIVE, null)));

            DevicesListView view = useCase.execute(TOKEN);

            assertThat(view.unavailable()).isFalse();
            assertThat(view.empty()).isFalse();
            assertThat(view.rows()).extracting(DeviceRow::statusLabel)
                    .containsExactly("Activo", "Vencido", "Revocado", "Activo");
            assertThat(view.rows()).extracting(DeviceRow::revoked).containsExactly(false, false, true, false);
            assertThat(view.rows().get(0).expiresLabel()).isEqualTo("31 de diciembre de 2027, 23:59");
            assertThat(view.rows().get(3).expiresLabel()).isNull();
            assertThat(view.rows().get(3).expiresAt()).isNull();
        }

        @Test
        @DisplayName("no device is an empty view, not an unavailable one")
        void noDevices() {
            when(client.listDevices(TOKEN)).thenReturn(List.of());

            DevicesListView view = useCase.execute(TOKEN);

            assertThat(view.empty()).isTrue();
            assertThat(view.unavailable()).isFalse();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.menta.bff.application.usecase.DeviceUseCasesTest#listFailures")
        @DisplayName("a failure of the API is the unavailable view, logged without the token")
        void failureIsUnavailable(RuntimeException failure, CapturedOutput output) {
            when(client.listDevices(TOKEN)).thenThrow(failure);

            DevicesListView view = useCase.execute(TOKEN);

            assertThat(view.unavailable()).isTrue();
            assertThat(view.empty()).isFalse();
            assertThat(view.rows()).isEmpty();
            assertThat(output.getAll()).doesNotContain(TOKEN);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("without an access token the API is not asked")
        void noToken(String token) {
            assertThat(useCase.execute(token).unavailable()).isTrue();
            verifyNoInteractions(client);
        }
    }

    static Stream<Arguments> invalidData() {
        return Stream.of(
                Arguments.of(null, "Sala 1"),
                Arguments.of("  ", "Sala 1"),
                Arguments.of("Lector", null),
                Arguments.of("Lector", " "),
                Arguments.of("x".repeat(121), "Sala 1"),
                Arguments.of("Lector", "x".repeat(161)));
    }

    static Stream<RuntimeException> listFailures() {
        return Stream.of(new ServiceUnavailableException("x"), new InvalidRequestException("x"));
    }

    @Nested
    @DisplayName("RegisterDeviceUseCaseImpl")
    class RegisterDevice {

        private RegisterDeviceUseCaseImpl useCase;

        @BeforeEach
        void setUp() {
            useCase = new RegisterDeviceUseCaseImpl(client, ZONE, CLOCK);
        }

        @Test
        @DisplayName("sends the trimmed data with the expiry at the end of the chosen day, and keeps the secret")
        void registers(CapturedOutput output) {
            Instant endOfDay = Instant.parse("2028-01-01T02:59:59Z");
            DeviceRegistration expected = new DeviceRegistration("Recepción - entrada", "Planta baja", endOfDay);
            when(client.registerDevice(TOKEN, expected))
                    .thenReturn(new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, endOfDay), SECRET));

            DeviceResult result = useCase.execute(TOKEN, "  Recepción - entrada ", " Planta baja ",
                    LocalDate.of(2027, 12, 31));

            assertThat(result.outcome()).isEqualTo(Outcome.SUCCESS);
            assertThat(result.secret()).isEqualTo(SECRET);
            assertThat(result.device().name()).isEqualTo("Recepción - entrada");
            assertThat(result.device().expiresLabel()).isEqualTo("31 de diciembre de 2027, 23:59");
            assertThat(result.toString()).doesNotContain(SECRET);
            assertThat(output.getAll()).doesNotContain(SECRET).doesNotContain(TOKEN);
        }

        @Test
        @DisplayName("without an expiry the device never expires")
        void registersWithoutExpiry() {
            when(client.registerDevice(TOKEN, new DeviceRegistration("Lector", "Sala 1", null)))
                    .thenReturn(new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, null), SECRET));

            DeviceResult result = useCase.execute(TOKEN, "Lector", "Sala 1", null);

            assertThat(result.outcome()).isEqualTo(Outcome.SUCCESS);
            assertThat(result.device().expiresAt()).isNull();
        }

        @Test
        @DisplayName("today is still a valid expiry day; yesterday is not, and the API is not asked")
        void expiryDay() {
            when(client.registerDevice(any(), any()))
                    .thenReturn(new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, null), SECRET));

            assertThat(useCase.execute(TOKEN, "Lector", "Sala 1", LocalDate.of(2026, 12, 31)).outcome())
                    .isEqualTo(Outcome.SUCCESS);
            verify(client).registerDevice(TOKEN,
                    new DeviceRegistration("Lector", "Sala 1", Instant.parse("2027-01-01T02:59:59Z")));

            client = mock(PhysicalDeviceManagementApiClient.class);
            useCase = new RegisterDeviceUseCaseImpl(client, ZONE, CLOCK);
            assertThat(useCase.execute(TOKEN, "Lector", "Sala 1", LocalDate.of(2026, 12, 30)).outcome())
                    .isEqualTo(Outcome.EXPIRY_IN_PAST);
            verifyNoInteractions(client);
        }

        @ParameterizedTest(name = "[{index}]")
        @MethodSource("com.menta.bff.application.usecase.DeviceUseCasesTest#invalidData")
        @DisplayName("blank or too long data is refused without asking the API")
        void invalidDataIsRefused(String name, String location) {
            assertThat(useCase.execute(TOKEN, name, location, null).outcome()).isEqualTo(Outcome.INVALID);
            verifyNoInteractions(client);
        }

        @Test
        @DisplayName("the longest name and location the API accepts are sent")
        void longestDataIsSent() {
            when(client.registerDevice(any(), any()))
                    .thenReturn(new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, null), SECRET));

            assertThat(useCase.execute(TOKEN, "x".repeat(120), "y".repeat(160), null).outcome())
                    .isEqualTo(Outcome.SUCCESS);
        }

        @ParameterizedTest(name = "{0} is {1}")
        @MethodSource("com.menta.bff.application.usecase.DeviceUseCasesTest#failures")
        @DisplayName("each failure of the port reads as its outcome")
        void failures(RuntimeException failure, Outcome outcome) {
            when(client.registerDevice(any(), any())).thenThrow(failure);

            assertThat(useCase.execute(TOKEN, "Lector", "Sala 1", null).outcome()).isEqualTo(outcome);
        }

        @Test
        @DisplayName("without an access token the API is not asked")
        void noToken() {
            assertThat(useCase.execute(" ", "Lector", "Sala 1", null).outcome()).isEqualTo(Outcome.UNAVAILABLE);
            assertThat(useCase.execute(null, "Lector", "Sala 1", null).outcome()).isEqualTo(Outcome.UNAVAILABLE);
            verifyNoInteractions(client);
        }
    }

    /** The three use cases that act on one device by its id share the same guards and failure mapping. */
    static Stream<Arguments> byIdUseCases() {
        return Stream.of(
                Arguments.of("get", (BiFunction<PhysicalDeviceManagementApiClient, Boolean, Object>) (c, stub) -> {
                    if (stub) {
                        when(c.getDevice(TOKEN, DEVICE_ID)).thenReturn(device(DeviceStatus.ACTIVE, null));
                    }
                    return new GetDeviceUseCaseImpl(c, ZONE, CLOCK);
                }),
                Arguments.of("rotate", (BiFunction<PhysicalDeviceManagementApiClient, Boolean, Object>) (c, stub) -> {
                    if (stub) {
                        when(c.rotateSecret(TOKEN, DEVICE_ID))
                                .thenReturn(new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, null), SECRET));
                    }
                    return new RotateDeviceSecretUseCaseImpl(c, ZONE, CLOCK);
                }),
                Arguments.of("revoke", (BiFunction<PhysicalDeviceManagementApiClient, Boolean, Object>) (c, stub) -> {
                    if (stub) {
                        when(c.revokeDevice(TOKEN, DEVICE_ID)).thenReturn(device(DeviceStatus.REVOKED, null));
                    }
                    return new RevokeDeviceUseCaseImpl(c, ZONE, CLOCK);
                }));
    }

    private static DeviceResult run(Object useCase, String token, String id) {
        if (useCase instanceof GetDeviceUseCase get) {
            return get.execute(token, id);
        }
        if (useCase instanceof RotateDeviceSecretUseCase rotate) {
            return rotate.execute(token, id);
        }
        return ((RevokeDeviceUseCase) useCase).execute(token, id);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("byIdUseCases")
    @DisplayName("by id: the id is trimmed and lower-cased before it is sent")
    void byIdNormalizesTheId(String name, BiFunction<PhysicalDeviceManagementApiClient, Boolean, Object> factory) {
        Object useCase = factory.apply(client, true);

        DeviceResult result = run(useCase, TOKEN, " " + DEVICE_ID.toUpperCase() + " ");

        assertThat(result.outcome()).isEqualTo(Outcome.SUCCESS);
        assertThat(result.device().id()).isEqualTo(DEVICE_ID);
        assertThat(result.toString()).doesNotContain(SECRET);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("byIdUseCases")
    @DisplayName("by id: an id that is not a UUID, or no token, never reaches the API")
    void byIdGuards(String name, BiFunction<PhysicalDeviceManagementApiClient, Boolean, Object> factory) {
        Object useCase = factory.apply(client, false);

        assertThat(run(useCase, TOKEN, "a/../b").outcome()).isEqualTo(Outcome.INVALID);
        assertThat(run(useCase, TOKEN, null).outcome()).isEqualTo(Outcome.INVALID);
        assertThat(run(useCase, null, DEVICE_ID).outcome()).isEqualTo(Outcome.UNAVAILABLE);
        assertThat(run(useCase, "", DEVICE_ID).outcome()).isEqualTo(Outcome.UNAVAILABLE);
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("rotate: the new secret is kept for the screen and never printed")
    void rotateKeepsTheSecret() {
        when(client.rotateSecret(TOKEN, DEVICE_ID))
                .thenReturn(new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, null), SECRET));

        DeviceResult result = new RotateDeviceSecretUseCaseImpl(client, ZONE, CLOCK).execute(TOKEN, DEVICE_ID);

        assertThat(result.secret()).isEqualTo(SECRET);
        assertThat(result.toString()).doesNotContain(SECRET);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @MethodSource("failures")
    @DisplayName("by id: each failure of the port reads as its outcome, for every action")
    void byIdFailures(RuntimeException failure, Outcome outcome, CapturedOutput output) {
        when(client.getDevice(TOKEN, DEVICE_ID)).thenThrow(failure);
        when(client.rotateSecret(TOKEN, DEVICE_ID)).thenThrow(failure);
        when(client.revokeDevice(TOKEN, DEVICE_ID)).thenThrow(failure);

        assertThat(new GetDeviceUseCaseImpl(client, ZONE, CLOCK).execute(TOKEN, DEVICE_ID).outcome())
                .isEqualTo(outcome);
        assertThat(new RotateDeviceSecretUseCaseImpl(client, ZONE, CLOCK).execute(TOKEN, DEVICE_ID).outcome())
                .isEqualTo(outcome);
        assertThat(new RevokeDeviceUseCaseImpl(client, ZONE, CLOCK).execute(TOKEN, DEVICE_ID).outcome())
                .isEqualTo(outcome);
        assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain(DEVICE_ID);
    }

    @Test
    @DisplayName("a secret-less device prints without a secret, and an issued secret never prints it")
    void toStringNeverPrintsTheSecret() {
        IssuedDeviceSecret issued = new IssuedDeviceSecret(device(DeviceStatus.ACTIVE, null), SECRET);

        assertThat(issued.toString()).doesNotContain(SECRET).contains("secret=***");
        assertThat(DeviceResult.of(Outcome.INVALID).toString()).contains("INVALID");
    }
}
