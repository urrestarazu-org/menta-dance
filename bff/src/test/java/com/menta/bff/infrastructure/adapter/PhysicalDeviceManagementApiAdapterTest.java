package com.menta.bff.infrastructure.adapter;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.menta.bff.application.dto.DeviceRegistration;
import com.menta.bff.application.dto.DeviceStatus;
import com.menta.bff.application.dto.IssuedDeviceSecret;
import com.menta.bff.application.dto.ManagedDevice;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.infrastructure.config.VirtualApiProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.reactive.function.client.WebClient;

@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("PhysicalDeviceManagementApiAdapter")
class PhysicalDeviceManagementApiAdapterTest {

    private static final String DEVICES = "/api/v1/admin/physical/devices";
    private static final String DEVICE_ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";
    private static final String TOKEN = "access-token-abc";
    private static final String SECRET = "raw-device-secret-value";
    private static final Duration GENEROUS_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);

    private PhysicalDeviceManagementApiAdapter adapter;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMock) {
        adapter = adapterWith(wireMock, GENEROUS_TIMEOUT);
    }

    private static PhysicalDeviceManagementApiAdapter adapterWith(WireMockRuntimeInfo wireMock, Duration timeout) {
        VirtualApiProperties properties = new VirtualApiProperties();
        properties.setBaseUrl(wireMock.getHttpBaseUrl());
        properties.setTimeout(timeout);
        return new PhysicalDeviceManagementApiAdapter(
                WebClient.builder().baseUrl(wireMock.getHttpBaseUrl()).build(), properties);
    }

    private static String deviceJson(String status, String expiresAt) {
        return ("{\"id\":\"%s\",\"name\":\"Recepción\",\"location\":\"Planta baja\",\"status\":\"%s\","
                + "\"expiresAt\":%s,\"createdAt\":\"2026-12-01T10:00:00Z\",\"updatedAt\":\"2026-12-01T10:00:00Z\"}")
                .formatted(DEVICE_ID, status, expiresAt == null ? "null" : "\"" + expiresAt + "\"");
    }

    private static String secretJson(String secret) {
        return "{\"device\":%s,\"secret\":%s}".formatted(deviceJson("ACTIVE", null),
                secret == null ? "null" : "\"" + secret + "\"");
    }

    private static void stubAny(int status, String contentType, String body) {
        stubFor(any(urlPathMatching(DEVICES + ".*")).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", contentType).withBody(body)));
    }

    private static void stubProblem(int status, String code) {
        stubAny(status, "application/problem+json",
                "{\"type\":\"https://menta.dance/problems/x\",\"status\":%d,\"detail\":\"secret-detail\",\"code\":\"%s\"}"
                        .formatted(status, code));
    }

    private static ManagedDevice activeDevice(Instant expiresAt) {
        return new ManagedDevice(DEVICE_ID, "Recepción", "Planta baja", DeviceStatus.ACTIVE, expiresAt);
    }

    // ---- list ----

    @Test
    @DisplayName("list: reads the devices with the bearer token")
    void listsDevices() {
        stubFor(get(urlEqualTo(DEVICES)).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"devices\":[%s,%s]}".formatted(deviceJson("ACTIVE", "2027-12-31T12:00:00Z"),
                        deviceJson("REVOKED", null)))));

        List<ManagedDevice> devices = adapter.listDevices(TOKEN);

        assertThat(devices).containsExactly(activeDevice(Instant.parse("2027-12-31T12:00:00Z")),
                new ManagedDevice(DEVICE_ID, "Recepción", "Planta baja", DeviceStatus.REVOKED, null));
        verify(getRequestedFor(urlEqualTo(DEVICES)).withHeader("Authorization", equalTo("Bearer " + TOKEN)));
    }

    @Test
    @DisplayName("list: an empty fleet is an empty list")
    void listsNoDevices() {
        stubAny(200, "application/json", "{\"devices\":[]}");

        assertThat(adapter.listDevices(TOKEN)).isEmpty();
    }

    static Stream<String> unusableLists() {
        return Stream.of("{}", "{\"devices\":null}", "not json", "",
                "{\"devices\":[{\"id\":\"x\",\"name\":\"a\",\"location\":\"b\"}]}",
                "{\"devices\":[{\"id\":\"x\",\"name\":\"a\",\"location\":\"b\",\"status\":\"UNKNOWN\"}]}",
                "{\"devices\":[{\"id\":\" \",\"name\":\"a\",\"location\":\"b\",\"status\":\"ACTIVE\"}]}",
                "{\"devices\":[{\"id\":\"x\",\"location\":\"b\",\"status\":\"ACTIVE\"}]}",
                "{\"devices\":[{\"id\":\"x\",\"name\":\"a\",\"status\":\"ACTIVE\"}]}",
                "{\"devices\":[null]}");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("unusableLists")
    @DisplayName("list: an incomplete or unreadable body is unavailable")
    void unusableListIsUnavailable(String body) {
        stubAny(200, "application/json", body);

        assertThatThrownBy(() -> adapter.listDevices(TOKEN))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("list: a 400 is an invalid request")
    void listBadRequest() {
        stubProblem(400, "INVALID_REQUEST");

        assertThatThrownBy(() -> adapter.listDevices(TOKEN))
                .isInstanceOf(PhysicalDeviceManagementApiClient.InvalidRequestException.class);
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {401, 403, 404, 409, 429, 500, 503, 201, 204})
    @DisplayName("list: any other status is unavailable, and the error body never reaches the message")
    void listOtherStatuses(int status) {
        stubProblem(status, "SOMETHING");

        assertThatThrownBy(() -> adapter.listDevices(TOKEN))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining("secret-detail").hasMessageNotContaining(TOKEN);
    }

    // ---- get ----

    @Test
    @DisplayName("get: the id travels as one encoded path segment")
    void getsOneDevice() {
        stubAny(200, "application/json", deviceJson("ACTIVE", null));

        assertThat(adapter.getDevice(TOKEN, DEVICE_ID)).isEqualTo(activeDevice(null));
        adapter.getDevice(TOKEN, "a/../b?x=1");

        verify(getRequestedFor(urlEqualTo(DEVICES + "/" + DEVICE_ID))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
        verify(getRequestedFor(urlEqualTo(DEVICES + "/a%2F..%2Fb%3Fx%3D1")));
    }

    @Test
    @DisplayName("get: a 404 DEVICE_NOT_FOUND is the typed not-found failure")
    void getNotFound() {
        stubProblem(404, "DEVICE_NOT_FOUND");

        assertThatThrownBy(() -> adapter.getDevice(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.DeviceNotFoundException.class)
                .hasMessageNotContaining("secret-detail");
    }

    @Test
    @DisplayName("get: a 400 is an invalid request")
    void getBadRequest() {
        stubProblem(400, "INVALID_REQUEST");

        assertThatThrownBy(() -> adapter.getDevice(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.InvalidRequestException.class);
    }

    static Stream<Arguments> otherNotFounds() {
        return Stream.of(
                Arguments.of(404, "{\"code\":\"SOMETHING_ELSE\"}"),
                Arguments.of(404, "{\"detail\":\"no code\"}"),
                Arguments.of(404, "<html>not json</html>"),
                Arguments.of(404, ""),
                Arguments.of(409, "{\"code\":\"DEVICE_ALREADY_REVOKED\"}"));
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("otherNotFounds")
    @DisplayName("get: a 404 without its code, or a 409, is unavailable")
    void getOtherProblems(int status, String body) {
        stubAny(status, "application/problem+json", body);

        assertThatThrownBy(() -> adapter.getDevice(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class);
    }

    // ---- register ----

    @Test
    @DisplayName("register: posts name, location and the ISO expiry, and returns the secret of a 201 unlogged")
    void registers(CapturedOutput output) {
        stubFor(post(urlEqualTo(DEVICES)).willReturn(aResponse().withStatus(201)
                .withHeader("Content-Type", "application/json").withBody(secretJson(SECRET))));
        Instant expiresAt = Instant.parse("2028-01-01T02:59:59Z");

        IssuedDeviceSecret issued = adapter.registerDevice(TOKEN,
                new DeviceRegistration("Recepción", "Planta baja", expiresAt));

        assertThat(issued.secret()).isEqualTo(SECRET);
        assertThat(issued.device()).isEqualTo(activeDevice(null));
        assertThat(issued.toString()).doesNotContain(SECRET);
        verify(postRequestedFor(urlEqualTo(DEVICES))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("{\"name\":\"Recepción\",\"location\":\"Planta baja\","
                        + "\"expiresAt\":\"2028-01-01T02:59:59Z\"}")));
        assertThat(output.getAll()).doesNotContain(SECRET).doesNotContain(TOKEN);
    }

    @Test
    @DisplayName("register: without an expiry it sends none")
    void registersWithoutExpiry() {
        stubAny(201, "application/json", secretJson(SECRET));

        adapter.registerDevice(TOKEN, new DeviceRegistration("Lector", "Sala 1", null));

        verify(postRequestedFor(urlEqualTo(DEVICES)).withRequestBody(
                equalToJson("{\"name\":\"Lector\",\"location\":\"Sala 1\",\"expiresAt\":null}")));
    }

    static Stream<String> unusableSecretAnswers() {
        return Stream.of(secretJson(null), secretJson(" "), "{\"secret\":\"" + SECRET + "\"}",
                "{\"device\":{\"id\":\"x\"},\"secret\":\"" + SECRET + "\"}", "not json", "");
    }

    @ParameterizedTest(name = "[{index}]")
    @MethodSource("unusableSecretAnswers")
    @DisplayName("register: a 201 without a usable device or secret is unavailable, and the secret is not logged")
    void unusableRegistration(String body, CapturedOutput output) {
        stubAny(201, "application/json", body);

        assertThatThrownBy(() -> adapter.registerDevice(TOKEN, new DeviceRegistration("Lector", "Sala 1", null)))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining(SECRET);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @ParameterizedTest(name = "API status {0}")
    @ValueSource(ints = {200, 401, 403, 404, 409, 429, 500})
    @DisplayName("register: any status but 201 or 400 is unavailable, even with a secret in the body")
    void registrationOtherStatuses(int status, CapturedOutput output) {
        stubAny(status, "application/json", secretJson(SECRET));

        assertThatThrownBy(() -> adapter.registerDevice(TOKEN, new DeviceRegistration("Lector", "Sala 1", null)))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class)
                .hasMessageNotContaining(SECRET);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("register: a 400 is an invalid request")
    void registrationBadRequest() {
        stubProblem(400, "INVALID_REQUEST");

        assertThatThrownBy(() -> adapter.registerDevice(TOKEN, new DeviceRegistration("Lector", "Sala 1", null)))
                .isInstanceOf(PhysicalDeviceManagementApiClient.InvalidRequestException.class);
    }

    // ---- rotate ----

    @Test
    @DisplayName("rotate: posts to the device's rotate-secret and returns the new secret of a 200")
    void rotates() {
        stubAny(200, "application/json", secretJson(SECRET));

        IssuedDeviceSecret issued = adapter.rotateSecret(TOKEN, DEVICE_ID);

        assertThat(issued.secret()).isEqualTo(SECRET);
        verify(postRequestedFor(urlEqualTo(DEVICES + "/" + DEVICE_ID + "/rotate-secret"))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
    }

    @Test
    @DisplayName("rotate: the id travels as one encoded path segment")
    void rotateEncodesTheId() {
        stubAny(200, "application/json", secretJson(SECRET));

        adapter.rotateSecret(TOKEN, "a/../b?x=1");

        verify(postRequestedFor(urlEqualTo(DEVICES + "/a%2F..%2Fb%3Fx%3D1/rotate-secret")));
    }

    @Test
    @DisplayName("rotate: a 409 DEVICE_REVOKED is the typed revoked failure; a 404 DEVICE_NOT_FOUND the not-found one")
    void rotateRefusals() {
        stubProblem(409, "DEVICE_REVOKED");
        assertThatThrownBy(() -> adapter.rotateSecret(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.DeviceRevokedException.class);

        stubProblem(404, "DEVICE_NOT_FOUND");
        assertThatThrownBy(() -> adapter.rotateSecret(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.DeviceNotFoundException.class);
    }

    @Test
    @DisplayName("rotate: a 409 with another code is unavailable")
    void rotateOtherConflict() {
        stubProblem(409, "DEVICE_ALREADY_REVOKED");

        assertThatThrownBy(() -> adapter.rotateSecret(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class);
    }

    // ---- revoke ----

    @Test
    @DisplayName("revoke: posts to the device's revoke and returns the device of a 200")
    void revokes() {
        stubAny(200, "application/json", deviceJson("REVOKED", null));

        ManagedDevice revoked = adapter.revokeDevice(TOKEN, DEVICE_ID);

        assertThat(revoked.status()).isEqualTo(DeviceStatus.REVOKED);
        verify(postRequestedFor(urlEqualTo(DEVICES + "/" + DEVICE_ID + "/revoke"))
                .withHeader("Authorization", equalTo("Bearer " + TOKEN)));
    }

    @Test
    @DisplayName("revoke: a 409 DEVICE_ALREADY_REVOKED is the typed revoked failure")
    void revokeAlreadyRevoked() {
        stubProblem(409, "DEVICE_ALREADY_REVOKED");

        assertThatThrownBy(() -> adapter.revokeDevice(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.DeviceRevokedException.class)
                .hasMessageNotContaining("secret-detail");
    }

    static Stream<Arguments> revokeOtherProblems() {
        return Stream.of(
                Arguments.of(409, "{\"code\":\"DEVICE_REVOKED\"}"),
                Arguments.of(409, "{\"detail\":\"no code\"}"),
                Arguments.of(409, "not json"),
                Arguments.of(409, ""),
                Arguments.of(404, "{\"code\":\"USER_NOT_FOUND\"}"));
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("revokeOtherProblems")
    @DisplayName("revoke: a 404 or 409 with another code, without one or unreadable is unavailable")
    void revokeOtherConflicts(int status, String body) {
        stubAny(status, "application/problem+json", body);

        assertThatThrownBy(() -> adapter.revokeDevice(TOKEN, DEVICE_ID))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class);
    }

    // ---- transport ----

    static Stream<Arguments> everyCall() {
        return Stream.of(
                Arguments.of("list", (Consumer<PhysicalDeviceManagementApiAdapter>) a -> a.listDevices(TOKEN)),
                Arguments.of("get", (Consumer<PhysicalDeviceManagementApiAdapter>) a -> a.getDevice(TOKEN, DEVICE_ID)),
                Arguments.of("register", (Consumer<PhysicalDeviceManagementApiAdapter>) a -> a.registerDevice(TOKEN,
                        new DeviceRegistration("Lector", "Sala 1", null))),
                Arguments.of("rotate", (Consumer<PhysicalDeviceManagementApiAdapter>) a -> a.rotateSecret(TOKEN,
                        DEVICE_ID)),
                Arguments.of("revoke", (Consumer<PhysicalDeviceManagementApiAdapter>) a -> a.revokeDevice(TOKEN,
                        DEVICE_ID)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyCall")
    @DisplayName("a transport fault is unavailable, logged without the token")
    void transportFault(String name, Consumer<PhysicalDeviceManagementApiAdapter> call, CapturedOutput output) {
        stubFor(any(urlPathMatching(DEVICES + ".*"))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        assertThatThrownBy(() -> call.accept(adapter))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class);
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyCall")
    @DisplayName("a reply slower than the timeout is unavailable")
    void timeout(String name, Consumer<PhysicalDeviceManagementApiAdapter> call, WireMockRuntimeInfo wireMock) {
        stubFor(any(urlPathMatching(DEVICES + ".*")).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody("{}").withFixedDelay(2000)));

        assertThatThrownBy(() -> call.accept(adapterWith(wireMock, SHORT_TIMEOUT)))
                .isInstanceOf(PhysicalDeviceManagementApiClient.ServiceUnavailableException.class);
    }
}
