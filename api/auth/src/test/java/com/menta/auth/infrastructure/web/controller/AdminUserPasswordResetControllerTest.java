package com.menta.auth.infrastructure.web.controller;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.dto.PasswordResetDelivery;
import com.menta.auth.application.dto.PasswordResetKind;
import com.menta.auth.application.port.in.AdminPasswordResetUseCase;
import com.menta.auth.domain.exception.UserIsDemoException;
import com.menta.auth.domain.exception.UserNotEligibleForPasswordResetException;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserStatus;
import com.menta.auth.infrastructure.web.dto.AdminPasswordResetResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * MockMvc slice for {@code POST /api/v1/admin/users/{userId}/password-reset} (#911). The ADMIN gate belongs to
 * {@code SecurityConfig} (see {@code SecurityConfigTest}).
 */
class AdminUserPasswordResetControllerTest {

    private static final UUID ADMIN_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID USER_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final String URL = "/api/v1/admin/users/{userId}/password-reset";
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-13T16:00:00Z");
    private static final String LINK = "https://menta.example/restablecer-contrasena/raw-token";

    private AdminPasswordResetUseCase useCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        useCase = mock(AdminPasswordResetUseCase.class);
        JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminUserPasswordResetController(useCase))
            .setControllerAdvice(new AdminUserExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();
    }

    private static Authentication admin() {
        return new UsernamePasswordAuthenticationToken(
            ADMIN_ID.toString(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
    }

    private org.springframework.test.web.servlet.ResultActions perform(String body) throws Exception {
        return mockMvc.perform(post(URL, USER_ID).contentType(MediaType.APPLICATION_JSON).content(body)
            .principal(admin()));
    }

    @Test
    void email_answers_202_without_a_link_and_acts_for_the_authenticated_admin() throws Exception {
        when(useCase.issue(any())).thenReturn(
            AdminPasswordResetResult.emailed(PasswordResetKind.PASSWORD_RESET, EXPIRES_AT));

        perform("{\"delivery\":\"EMAIL\"}")
            .andExpect(status().isAccepted())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.delivery", is("EMAIL")))
            .andExpect(jsonPath("$.kind", is("PASSWORD_RESET")))
            .andExpect(jsonPath("$.link", nullValue()))
            .andExpect(jsonPath("$.expiresAt", is("2026-12-13T16:00:00Z")));

        verify(useCase).issue(new AdminPasswordResetCommand(ADMIN_ID, USER_ID, PasswordResetDelivery.EMAIL));
    }

    @Test
    void link_answers_200_with_the_link_and_no_store() throws Exception {
        when(useCase.issue(any())).thenReturn(
            AdminPasswordResetResult.linked(PasswordResetKind.ACTIVATION, EXPIRES_AT, LINK));

        perform("{\"delivery\":\"LINK\"}")
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.delivery", is("LINK")))
            .andExpect(jsonPath("$.kind", is("ACTIVATION")))
            .andExpect(jsonPath("$.link", is(LINK)))
            .andExpect(jsonPath("$.expiresAt", is("2026-12-13T16:00:00Z")));

        verify(useCase).issue(new AdminPasswordResetCommand(ADMIN_ID, USER_ID, PasswordResetDelivery.LINK));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"delivery\":null}", "{\"delivery\":\"SMS\"}", "{\"delivery\":\"link\"}",
        "not json", ""})
    void rejects_a_missing_or_unknown_delivery(String body) throws Exception {
        perform(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")));

        verifyNoInteractions(useCase);
    }

    @Test
    void rejects_a_user_id_that_is_not_a_uuid() throws Exception {
        mockMvc.perform(post(URL, "not-a-uuid").contentType(MediaType.APPLICATION_JSON)
                .content("{\"delivery\":\"LINK\"}").principal(admin()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")));

        verifyNoInteractions(useCase);
    }

    @Test
    void an_unknown_user_is_404() throws Exception {
        when(useCase.issue(any())).thenThrow(new UserNotFoundException(UserId.of(USER_ID)));

        perform("{\"delivery\":\"LINK\"}")
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code", is("USER_NOT_FOUND")));
    }

    @Test
    void a_demo_account_is_409_user_is_demo() throws Exception {
        when(useCase.issue(any())).thenThrow(new UserIsDemoException());

        perform("{\"delivery\":\"EMAIL\"}")
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code", is("USER_IS_DEMO")))
            .andExpect(jsonPath("$.detail", is("Las cuentas de demostración no admiten restablecer la contraseña.")));
    }

    @Test
    void a_frozen_account_is_409_not_eligible_without_echoing_the_status() throws Exception {
        when(useCase.issue(any())).thenThrow(new UserNotEligibleForPasswordResetException(UserStatus.LOCKED));

        perform("{\"delivery\":\"LINK\"}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code", is("USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET")))
            .andExpect(jsonPath("$.detail", is("El estado de la cuenta no permite restablecer la contraseña.")));
    }

    @Test
    void the_response_never_prints_the_link() {
        AdminPasswordResetResponse response = AdminPasswordResetResponse.from(
            AdminPasswordResetResult.linked(PasswordResetKind.PASSWORD_RESET, EXPIRES_AT, LINK));

        org.assertj.core.api.Assertions.assertThat(response.toString()).doesNotContain("raw-token")
            .contains("PASSWORD_RESET");
    }
}
