package com.menta.bff.infrastructure.web.controller;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ConcurrentModel;

/** Replaces the controller handlers of #553 that the container never reached (see the advice Javadoc). */
@DisplayName("ProofUploadTooBigAdvice")
class ProofUploadTooBigAdviceTest {

    private final ProofUploadTooBigAdvice advice = new ProofUploadTooBigAdvice();

    @ParameterizedTest(name = "{0} leads back to {1}")
    @CsvSource({
        "/compras/transferencia/comprobante, /compras/transferencia, /classes",
        "/suscripciones/transferencia/comprobante, /suscripciones/transferencia, /plans"})
    @DisplayName("a file over the upload limit becomes a Spanish 400 notice that leads back to the instructions")
    void tooBig(String path, String back, String home) {
        MockHttpServletResponse response = new MockHttpServletResponse();
        ConcurrentModel model = new ConcurrentModel();

        String view = advice.proofTooBig(new MockHttpServletRequest("POST", path), response, model);

        assertThat(view).isEqualTo("purchase-notice");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(model.getAttribute("message").toString()).contains("5 MB");
        assertThat(model.getAttribute("linkHref")).isEqualTo(back);
        assertThat(model.getAttribute("breadcrumbHref")).isEqualTo(home);
    }

    @Test
    @DisplayName("inside the error dispatch that follows a container rejection, the original path decides")
    void errorDispatch() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/error");
        request.setDispatcherType(DispatcherType.ERROR);
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/suscripciones/transferencia/comprobante");
        MockHttpServletResponse response = new MockHttpServletResponse();
        ConcurrentModel model = new ConcurrentModel();

        advice.proofTooBig(request, response, model);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(model.getAttribute("linkHref")).isEqualTo("/suscripciones/transferencia");
    }

    @Test
    @DisplayName("any other path gets a plain 413 notice")
    void otherPath() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        ConcurrentModel model = new ConcurrentModel();

        String view = advice.proofTooBig(new MockHttpServletRequest("POST", "/otra"), response, model);

        assertThat(view).isEqualTo("purchase-notice");
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(model.getAttribute("linkHref")).isEqualTo("/");
    }
}
