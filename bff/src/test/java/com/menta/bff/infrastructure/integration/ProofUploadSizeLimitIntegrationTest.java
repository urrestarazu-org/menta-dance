package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * A proof over the multipart limit, sent over real HTTP to the embedded container: MockMvc does not
 * enforce {@code spring.servlet.multipart}, so only this tier proves the student gets the Spanish
 * notice instead of an empty 413 (#553, #362). The form fields go in the order the rendered form has
 * them, the CSRF token included.
 */
@DisplayName("Proof upload size limit integration tests")
class ProofUploadSizeLimitIntegrationTest extends BaseIntegrationTest {

    private static final String PAYMENT_ID = "00000000-0000-0000-0000-0000000000a1";
    private static final String BOUNDARY = "menta-boundary";
    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

    @LocalServerPort
    private int port;

    private Cookie studentSession() throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withHeader("X-Refresh-Token", "refresh-token-abc")
                .withBody("{\"access_token\": \"%s\", \"token_type\": \"Bearer\", \"expires_in\": 3600}"
                        .formatted(TestAccessTokens.withRole("STUDENT")))));
        Cookie session = mockMvc.perform(post("/login").param("email", "user@example.com")
                .param("password", "Password1").with(csrf())).andReturn().getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        return session;
    }

    /** A CSRF token of the session, read from a rendered form as the browser would. */
    private String csrfToken(Cookie session) throws Exception {
        String html = mockMvc.perform(get("/plans").cookie(session)).andReturn().getResponse().getContentAsString();
        Matcher token = CSRF.matcher(html);
        assertThat(token.find()).isTrue();
        return token.group(1);
    }

    private static byte[] multipartBody(String token, int fileSize) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"_csrf\"\r\n\r\n" + token
                + "\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"paymentId\"\r\n\r\n" + PAYMENT_ID
                + "\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"r.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(new byte[fileSize]);
        body.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }

    @ParameterizedTest(name = "a 5.5 MB proof posted to {0} is a Spanish 400 leading back to {1}")
    @CsvSource({
        "/compras/transferencia/comprobante, /compras/transferencia",
        "/suscripciones/transferencia/comprobante, /suscripciones/transferencia"})
    void tooBigProof(String proofPath, String instructionsPath) throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/billing/plans")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json").withBody("{\"plans\": []}")));
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/billing/subscriptions/me")).willReturn(aResponse()
                .withStatus(404).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\": 404, \"code\": \"NO_SUBSCRIPTION\"}")));
        Cookie session = studentSession();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + proofPath))
                .header("Cookie", "SESSION=" + session.getValue())
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody(csrfToken(session), 5_500_000)))
                .build();

        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.body()).contains("Comprobante inválido").contains("hasta 5 MB")
                .contains("href=\"" + instructionsPath + "\"");
        assertThat(WIRE_MOCK_SERVER.findAll(postRequestedFor(urlMatching("/api/v1/billing/payments/.*"))))
                .isEmpty();
    }
}
