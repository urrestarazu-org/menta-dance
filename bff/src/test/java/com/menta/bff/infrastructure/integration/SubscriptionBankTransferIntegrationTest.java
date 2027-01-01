package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Subscription paid by bank transfer (#362) through the rendered HTML against a WireMock-stubbed
 * Billing API: the payment method group of the plans page, the shared instructions page, the proof
 * upload and the payment status page. Field names are read from the forms, never hard-coded, so a
 * template/controller mismatch breaks the build.
 */
@DisplayName("Subscription bank transfer integration tests")
class SubscriptionBankTransferIntegrationTest extends BaseIntegrationTest {

    private static final String PLAN_ID = "00000000-0000-0000-0000-0000000000c1";
    private static final String PAYMENT_ID = "00000000-0000-0000-0000-0000000000a1";
    private static final String PLANS = "/api/v1/billing/plans";
    private static final String ME = "/api/v1/billing/subscriptions/me";
    private static final String SUBSCRIPTIONS = "/api/v1/billing/subscriptions";
    private static final String PAYMENT = "/api/v1/billing/payments/" + PAYMENT_ID;
    private static final String UPSTREAM_PROOF = PAYMENT + "/proof";
    private static final String INSTRUCTIONS = "/suscripciones/transferencia";
    private static final String PROOF = INSTRUCTIONS + "/comprobante";
    private static final String STATUS = "/compras/estado";
    private static final String STUDENT_TOKEN = TestAccessTokens.withRole("STUDENT");

    private static final String PLANS_BODY =
            """
            {"plans": [{"id": "%s", "name": "Plan Mensual", "description": "Un mes", "price": 4999.50,
               "currency": "ARS", "durationDays": 30, "featured": false}]}
            """.formatted(PLAN_ID);

    private static final String TRANSFER_BODY =
            """
            {"subscriptionId": "s-1", "paymentId": "%s", "planId": "%s", "status": "PENDING",
             "providerPreferenceId": null, "externalReference": "SUB-%s", "checkoutUrl": null,
             "overlapNotice": null,
             "bankTransferInstructions": {"cbu": "0000003100010000000001", "alias": "menta.dance",
               "holder": "Menta Dance SRL", "cuit": "30-12345678-9",
               "amount": {"amount": 4999.50, "currency": "ARS"}, "reference": "SUB-%s"}}
            """.formatted(PAYMENT_ID, PLAN_ID, PAYMENT_ID, PAYMENT_ID);

    private static final Pattern FORM = Pattern.compile("<form[^>]*action=\"([^\"]+)\"[^>]*>(.*?)</form>",
            Pattern.DOTALL);
    private static final Pattern INPUT = Pattern.compile("<input[^>]*>");
    private static final Pattern NAME = Pattern.compile("name=\"([^\"]+)\"");
    private static final Pattern VALUE = Pattern.compile("value=\"([^\"]*)\"");

    private static void stubJson(MappingBuilder mapping, int status, String body) {
        WIRE_MOCK_SERVER.stubFor(mapping.willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body)));
    }

    private static void stubProblem(MappingBuilder mapping, int status, String code) {
        stubJson(mapping, status, "{\"status\":" + status + ",\"code\":\"" + code + "\"}");
    }

    private static void stubPaymentStatus(String status) {
        stubJson(WireMock.get(urlEqualTo(PAYMENT)), 200, "{\"status\":\"" + status
                + "\",\"createdAt\":\"2026-10-10T12:00:00Z\",\"updatedAt\":\"2026-10-10T12:01:00Z\","
                + "\"fulfillment\":null}");
    }

    private Cookie logIn(String role) throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json")
                .withHeader("X-Refresh-Token", "refresh-token-abc")
                .withBody("{\"access_token\": \"%s\", \"token_type\": \"Bearer\", \"expires_in\": 3600}"
                        .formatted(TestAccessTokens.withRole(role)))));
        Cookie session = mockMvc.perform(post("/login").param("email", "user@example.com")
                        .param("password", "Password1").with(csrf()))
                .andReturn().getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        return session;
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    /** The fields of the first form posting to the action; the checked radio wins over the others. */
    private static Map<String, String> formPostingTo(String html, String action) {
        Matcher form = FORM.matcher(html);
        while (form.find()) {
            if (!form.group(1).equals(action)) {
                continue;
            }
            Map<String, String> fields = new LinkedHashMap<>();
            Matcher input = INPUT.matcher(form.group(2));
            while (input.find()) {
                String tag = input.group();
                Matcher name = NAME.matcher(tag);
                Matcher value = VALUE.matcher(tag);
                boolean radio = tag.contains("type=\"radio\"");
                if (name.find() && !"_csrf".equals(name.group(1)) && (!radio || tag.contains("checked"))) {
                    fields.put(name.group(1), value.find() ? value.group(1) : "");
                }
            }
            return fields;
        }
        throw new AssertionError("no form posting to " + action);
    }

    private ResultActions submit(Cookie session, Map<String, String> fields) throws Exception {
        MockHttpServletRequestBuilder request = post("/suscripciones").cookie(session).with(csrf());
        fields.forEach(request::param);
        return mockMvc.perform(request);
    }

    private String plansPage(Cookie session) throws Exception {
        stubJson(WireMock.get(urlEqualTo(PLANS)), 200, PLANS_BODY);
        stubProblem(WireMock.get(urlEqualTo(ME)), 404, "NO_SUBSCRIPTION");
        return body(mockMvc.perform(get("/plans").cookie(session)).andExpect(status().isOk()));
    }

    /** The plans form with the transfer option chosen, as the browser would post it. */
    private Map<String, String> transferForm(Cookie session) throws Exception {
        Map<String, String> form = formPostingTo(plansPage(session), "/suscripciones");
        form.put("paymentMethod", "BANK_TRANSFER");
        return form;
    }

    private String instructionsPage(Cookie session) throws Exception {
        Map<String, String> form = transferForm(session);
        stubJson(WireMock.post(urlEqualTo(SUBSCRIPTIONS)), 201, TRANSFER_BODY);
        submit(session, form).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl(INSTRUCTIONS))
                .andExpect(header().string("Cache-Control", "no-store"));
        return body(mockMvc.perform(get(INSTRUCTIONS).cookie(session)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")));
    }

    private ResultActions uploadProof(Cookie session, MockMultipartFile file) throws Exception {
        return mockMvc.perform(multipart(PROOF).file(file).cookie(session).param("paymentId", PAYMENT_ID)
                .with(csrf()));
    }

    private static MockMultipartFile png() {
        return new MockMultipartFile("file", "recibo.png", "image/png", new byte[] {1, 2, 3});
    }

    @Test
    @DisplayName("the plans page offers an accessible payment method group, online payment checked by default")
    void plansOfferThePaymentMethods() throws Exception {
        String html = plansPage(logIn("STUDENT"));

        assertThat(html).contains("<legend class=\"field-label\">Medio de pago</legend>")
                .containsPattern("<input type=\"radio\" name=\"paymentMethod\" value=\"MERCADO_PAGO\" checked\\s+"
                        + "id=\"payment-online-0\">")
                .contains("<label for=\"payment-online-0\">Pago online (Mercado Pago)</label>")
                .containsPattern("<input type=\"radio\" name=\"paymentMethod\" value=\"BANK_TRANSFER\"\\s+"
                        + "id=\"payment-transfer-0\">")
                .contains("<label for=\"payment-transfer-0\">Transferencia bancaria</label>");
        assertThat(formPostingTo(html, "/suscripciones")).containsEntry("planId", PLAN_ID)
                .containsEntry("paymentMethod", "MERCADO_PAGO").containsKey("idempotencyKey");
    }

    @Test
    @DisplayName("choosing the transfer shows the bank data, amount, reference and plan, and the proof form")
    void transferInstructions() throws Exception {
        Cookie session = logIn("STUDENT");
        Map<String, String> form = transferForm(session);
        stubJson(WireMock.post(urlEqualTo(SUBSCRIPTIONS)), 201, TRANSFER_BODY);
        submit(session, form).andExpect(redirectedUrl(INSTRUCTIONS));
        String html = body(mockMvc.perform(get(INSTRUCTIONS).cookie(session)).andExpect(status().isOk()));

        assertThat(mainOf(html)).contains("0000003100010000000001", "menta.dance", "Menta Dance SRL",
                "30-12345678-9", "4.999,50", "SUB-" + PAYMENT_ID, "Plan Mensual",
                "te avisamos cuando verifiquemos tu pago", "href=\"/plans\"")
                .doesNotContain("Pagado").doesNotContain("activa.");
        assertThat(formPostingTo(html, PROOF)).containsEntry("paymentId", PAYMENT_ID).containsKey("file");
        assertThat(html).contains("enctype=\"multipart/form-data\"").contains("name=\"_csrf\"")
                .contains("href=\"/compras/estado?paymentId=" + PAYMENT_ID + "\"");
        WIRE_MOCK_SERVER.verify(postRequestedFor(urlEqualTo(SUBSCRIPTIONS))
                .withHeader("Authorization", equalTo("Bearer " + STUDENT_TOKEN))
                .withRequestBody(matchingJsonPath("$.planId", equalTo(PLAN_ID)))
                .withRequestBody(matchingJsonPath("$.paymentMethod", equalTo("BANK_TRANSFER")))
                .withRequestBody(matchingJsonPath("$.idempotencyKey",
                        equalTo(form.get("idempotencyKey") + "-transfer"))));
    }

    @Test
    @DisplayName("the instructions survive a reload, and without a started transfer the page leads to the plans")
    void reloadAndNoTransfer() throws Exception {
        Cookie fresh = logIn("STUDENT");
        mockMvc.perform(get(INSTRUCTIONS).cookie(fresh)).andExpect(redirectedUrl("/plans"));

        Cookie session = logIn("STUDENT");
        instructionsPage(session);
        String again = body(mockMvc.perform(get(INSTRUCTIONS).cookie(session)).andExpect(status().isOk()));
        assertThat(again).contains("SUB-" + PAYMENT_ID);
        WIRE_MOCK_SERVER.verify(1, postRequestedFor(urlEqualTo(SUBSCRIPTIONS)));
    }

    @Test
    @DisplayName("the online option still goes to Mercado Pago with the untouched key")
    void onlineOptionUnchanged() throws Exception {
        Cookie session = logIn("STUDENT");
        Map<String, String> form = formPostingTo(plansPage(session), "/suscripciones");
        stubJson(WireMock.post(urlEqualTo(SUBSCRIPTIONS)), 201,
                """
                {"subscriptionId": "s-1", "paymentId": "%s", "planId": "%s", "status": "PENDING",
                 "providerPreferenceId": "pref-1", "externalReference": "ref-1",
                 "checkoutUrl": "https://pay.example.com/checkout/1", "overlapNotice": null,
                 "bankTransferInstructions": null}
                """.formatted(PAYMENT_ID, PLAN_ID));

        submit(session, form).andExpect(redirectedUrl("https://pay.example.com/checkout/1"));

        WIRE_MOCK_SERVER.verify(postRequestedFor(urlEqualTo(SUBSCRIPTIONS))
                .withRequestBody(matchingJsonPath("$.paymentMethod", equalTo("MERCADO_PAGO")))
                .withRequestBody(matchingJsonPath("$.idempotencyKey", equalTo(form.get("idempotencyKey")))));
    }

    @ParameterizedTest(name = "transfer checkout {0} {1} is a Spanish notice")
    @CsvSource({
        "409, SUBSCRIPTION_ALREADY_ACTIVE, Ya tenés una suscripción",
        "422, PAYMENT_METHOD_NOT_ACCEPTED, no acepta el medio de pago",
        "422, PLAN_NOT_AVAILABLE, no está disponible",
        "429, BANK_TRANSFER_RATE_LIMITED, Intentá de nuevo más tarde",
        "400, INVALID_REQUEST, Datos inválidos",
        "503, BILLING_DEGRADED, Servicio no disponible"})
    void transferCheckoutFailures(int status, String code, String text) throws Exception {
        Cookie session = logIn("STUDENT");
        Map<String, String> form = transferForm(session);
        stubProblem(WireMock.post(urlEqualTo(SUBSCRIPTIONS)), status, code);

        String html = body(submit(session, form).andExpect(status().is(status)));

        assertThat(html).contains(text).contains("href=\"/plans\"").doesNotContain(code);
        mockMvc.perform(get(INSTRUCTIONS).cookie(session)).andExpect(redirectedUrl("/plans"));
    }

    @Test
    @DisplayName("an answer without instructions or amount is a service notice, never an instructions page")
    void incompleteTransferAnswer() throws Exception {
        Cookie session = logIn("STUDENT");
        Map<String, String> form = transferForm(session);
        stubJson(WireMock.post(urlEqualTo(SUBSCRIPTIONS)), 201,
                "{\"paymentId\": \"" + PAYMENT_ID + "\", \"bankTransferInstructions\": {\"cbu\": \"1\", "
                        + "\"amount\": null}}");

        submit(session, form).andExpect(status().isServiceUnavailable());
        mockMvc.perform(get(INSTRUCTIONS).cookie(session)).andExpect(redirectedUrl("/plans"));
    }

    @Test
    @DisplayName("a proof is forwarded with the student's token and the notice says it will be verified")
    void proofUpload() throws Exception {
        Cookie session = logIn("STUDENT");
        instructionsPage(session);
        WIRE_MOCK_SERVER.stubFor(WireMock.post(urlEqualTo(UPSTREAM_PROOF)).willReturn(aResponse().withStatus(200)));

        String html = body(uploadProof(session, png()).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")));

        assertThat(mainOf(html)).contains("Recibimos tu comprobante", "lo vamos a verificar",
                        "Te avisamos cuando verifiquemos tu pago", "href=\"/compras/estado?paymentId=" + PAYMENT_ID)
                .doesNotContain("Pagado").doesNotContain("activa");
        WIRE_MOCK_SERVER.verify(postRequestedFor(urlEqualTo(UPSTREAM_PROOF))
                .withHeader("Authorization", equalTo("Bearer " + STUDENT_TOKEN)));
    }

    @ParameterizedTest(name = "proof {0} {1} leads to {2}")
    @CsvSource({
        "400, PAYMENT_PROOF_REJECTED, /suscripciones/transferencia, Comprobante inválido",
        "429, BANK_TRANSFER_RATE_LIMITED, /suscripciones/transferencia, Demasiados comprobantes",
        "503, BILLING_DEGRADED, /suscripciones/transferencia, Servicio no disponible",
        "404, PAYMENT_NOT_FOUND, /plans, Pago no encontrado"})
    void proofFailures(int status, String code, String back, String title) throws Exception {
        Cookie session = logIn("STUDENT");
        instructionsPage(session);
        stubProblem(WireMock.post(urlEqualTo(UPSTREAM_PROOF)), status, code);

        String html = body(uploadProof(session, png()).andExpect(status().is(status)));

        assertThat(html).contains(title).contains("href=\"" + back + "\"").doesNotContain(code);
        mockMvc.perform(get(INSTRUCTIONS).cookie(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("an empty or missing file, or a malformed payment id, is refused without calling the API")
    void emptyProof() throws Exception {
        Cookie session = logIn("STUDENT");
        instructionsPage(session);

        String html = body(uploadProof(session, new MockMultipartFile("file", "r.png", "image/png", new byte[0]))
                .andExpect(status().isBadRequest()));
        assertThat(html).contains("PNG o JPG, o un PDF, de hasta 5 MB").contains("href=\"" + INSTRUCTIONS + "\"");
        mockMvc.perform(multipart(PROOF).cookie(session).param("paymentId", PAYMENT_ID).with(csrf()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(multipart(PROOF).file(png()).cookie(session).param("paymentId", "../x").with(csrf()))
                .andExpect(status().isBadRequest());

        assertThat(WIRE_MOCK_SERVER.findAll(postRequestedFor(urlEqualTo(UPSTREAM_PROOF)))).isEmpty();
    }

    @Test
    @DisplayName("the transfer start and the proof upload without the CSRF token are refused with 403")
    void postsNeedCsrf() throws Exception {
        Cookie session = logIn("STUDENT");
        Map<String, String> form = transferForm(session);
        MockHttpServletRequestBuilder start = post("/suscripciones").cookie(session);
        form.forEach(start::param);

        mockMvc.perform(start).andExpect(status().isForbidden());
        mockMvc.perform(multipart(PROOF).file(png()).cookie(session).param("paymentId", PAYMENT_ID))
                .andExpect(status().isForbidden());

        assertThat(WIRE_MOCK_SERVER.findAll(postRequestedFor(urlEqualTo(SUBSCRIPTIONS)))).isEmpty();
        assertThat(WIRE_MOCK_SERVER.findAll(postRequestedFor(urlEqualTo(UPSTREAM_PROOF)))).isEmpty();
    }

    @Test
    @DisplayName("anonymous visitors are sent to the login from every page of the section")
    void anonymousGoesToLogin() throws Exception {
        mockMvc.perform(get(INSTRUCTIONS)).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(multipart(PROOF).file(png()).param("paymentId", PAYMENT_ID).with(csrf()))
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get(STATUS).param("paymentId", PAYMENT_ID)).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post("/suscripciones").param("planId", PLAN_ID).param("idempotencyKey", "k")
                .param("paymentMethod", "BANK_TRANSFER").with(csrf())).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("a signed-in user without the student role gets 403 and the API is never called")
    void otherRolesAreForbidden() throws Exception {
        Cookie admin = logIn("ADMIN");

        mockMvc.perform(get(INSTRUCTIONS).cookie(admin)).andExpect(status().isForbidden());
        mockMvc.perform(multipart(PROOF).file(png()).cookie(admin).param("paymentId", PAYMENT_ID).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(STATUS).cookie(admin).param("paymentId", PAYMENT_ID)).andExpect(status().isForbidden());
        mockMvc.perform(post("/suscripciones").cookie(admin).param("planId", PLAN_ID).param("idempotencyKey", "k")
                .param("paymentMethod", "BANK_TRANSFER").with(csrf())).andExpect(status().isForbidden());

        assertThat(WIRE_MOCK_SERVER.findAll(postRequestedFor(urlMatching("/api/v1/billing/.*")))).isEmpty();
        assertThat(WIRE_MOCK_SERVER.findAll(getRequestedFor(urlEqualTo(PAYMENT)))).isEmpty();
    }

    @ParameterizedTest(name = "payment status {0} reads as {1}")
    @CsvSource({
        "AWAITING_MANUAL_VERIFICATION, Pendiente de verificación, Actualizar",
        "COMPLETED, Aprobado, Ir a mi panel",
        "REJECTED, Rechazado, Ver planes",
        "EXPIRED, Vencido, Ver planes",
        "CANCELLED, Cancelado, Ver planes"})
    void statusPage(String upstream, String label, String mainLink) throws Exception {
        Cookie session = logIn("STUDENT");
        instructionsPage(session);
        stubPaymentStatus(upstream);

        String html = mainOf(body(mockMvc.perform(get(STATUS).cookie(session).param("paymentId", PAYMENT_ID))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))));

        assertThat(html).contains(">" + label + "</span>").contains(mainLink).contains("role=\"status\"")
                .contains("href=\"/dashboard/history\"").doesNotContain(upstream);
        WIRE_MOCK_SERVER.verify(getRequestedFor(urlEqualTo(PAYMENT))
                .withHeader("Authorization", equalTo("Bearer " + STUDENT_TOKEN)));
    }

    @Test
    @DisplayName("an approved payment links to the dashboard and a rejected one explains how to retry from the plans")
    void statusFollowUps() throws Exception {
        Cookie session = logIn("STUDENT");
        instructionsPage(session);

        stubPaymentStatus("COMPLETED");
        String approved = body(mockMvc.perform(get(STATUS).cookie(session).param("paymentId", PAYMENT_ID)));
        assertThat(mainOf(approved)).contains("href=\"/dashboard\"").contains("Tu pago fue aprobado.");

        stubPaymentStatus("REJECTED");
        String rejected = body(mockMvc.perform(get(STATUS).cookie(session).param("paymentId", PAYMENT_ID)));
        assertThat(mainOf(rejected)).contains("href=\"/plans\"").contains("Podés volver a intentarlo");
    }

    @Test
    @DisplayName("a payment that is not the latest transfer of the session still shows its status, with the history")
    void statusWithoutSessionTransfer() throws Exception {
        stubPaymentStatus("AWAITING_MANUAL_VERIFICATION");

        String html = mainOf(body(mockMvc.perform(get(STATUS).cookie(logIn("STUDENT")).param("paymentId",
                PAYMENT_ID)).andExpect(status().isOk())));

        assertThat(html).contains("Pendiente de verificación").contains("href=\"/dashboard/history\"")
                .doesNotContain("href=\"" + INSTRUCTIONS + "\"");
    }

    @Test
    @DisplayName("a malformed payment id is a 404 without calling the API")
    void malformedPaymentId() throws Exception {
        Cookie session = logIn("STUDENT");

        mockMvc.perform(get(STATUS).cookie(session).param("paymentId", "not-a-uuid"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(STATUS).cookie(session)).andExpect(status().isNotFound());

        assertThat(WIRE_MOCK_SERVER.findAll(getRequestedFor(urlMatching("/api/v1/billing/payments/.*")))).isEmpty();
    }

    @Test
    @DisplayName("a payment of someone else (404 upstream) is a 404 without details, and an outage is a 503")
    void foreignPaymentAndOutage() throws Exception {
        Cookie session = logIn("STUDENT");

        stubProblem(WireMock.get(urlEqualTo(PAYMENT)), 404, "PAYMENT_NOT_FOUND");
        String html = body(mockMvc.perform(get(STATUS).cookie(session).param("paymentId", PAYMENT_ID))
                .andExpect(status().isNotFound()));
        assertThat(html).contains("Pago no encontrado").doesNotContain("PAYMENT_NOT_FOUND");

        stubProblem(WireMock.get(urlEqualTo(PAYMENT)), 503, "BILLING_DEGRADED");
        mockMvc.perform(get(STATUS).cookie(session).param("paymentId", PAYMENT_ID))
                .andExpect(status().isServiceUnavailable());
    }
}
