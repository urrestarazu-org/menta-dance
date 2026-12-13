package com.menta.auth.infrastructure.web.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.in.UpdateUserProfileUseCase;
import com.menta.auth.domain.exception.DemoUserProfileNotEditableException;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserStatus;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** MockMvc slice for {@code PATCH /api/v1/admin/users/{userId}/profile} (#917). */
class AdminUserProfileControllerTest {

    private static final String URL = "/api/v1/admin/users/{userId}/profile";
    private static final UUID ADMIN_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID USER_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

    private UpdateUserProfileUseCase useCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        useCase = mock(UpdateUserProfileUseCase.class);
        JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminUserProfileController(useCase))
            .setControllerAdvice(new AdminUserExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();
    }

    private static Authentication admin() {
        return new UsernamePasswordAuthenticationToken(
            ADMIN_ID.toString(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
    }

    private ResultActions perform(Object userId, String body) throws Exception {
        return mockMvc.perform(patch(URL, userId).contentType(MediaType.APPLICATION_JSON).content(body)
            .principal(admin()));
    }

    @Test
    void answers_200_with_the_updated_user_and_acts_for_the_authenticated_admin() throws Exception {
        when(useCase.updateProfile(any())).thenReturn(new UserSummary(
            USER_ID.toString(), "grace@example.com", "Grace", "Hopper", Role.STUDENT, UserStatus.ACTIVE, false,
            Instant.parse("2026-10-01T09:30:00Z")
        ));

        perform(USER_ID, "{\"firstName\":\"Grace\",\"lastName\":\"Hopper\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id", is(USER_ID.toString())))
            .andExpect(jsonPath("$.firstName", is("Grace")))
            .andExpect(jsonPath("$.lastName", is("Hopper")))
            .andExpect(jsonPath("$.role", is("STUDENT")))
            .andExpect(jsonPath("$.createdAt", is("2026-10-01T09:30:00Z")));

        verify(useCase).updateProfile(new UpdateUserProfileCommand(ADMIN_ID, USER_ID, "Grace", "Hopper"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}", "{\"firstName\":\"Grace\"}", "{\"lastName\":\"Hopper\"}",
        "{\"firstName\":null,\"lastName\":\"Hopper\"}", "{\"firstName\":\"  \",\"lastName\":\"Hopper\"}",
        "{\"firstName\":\"Grace\",\"lastName\":\"\"}", "not json", ""
    })
    void rejects_a_missing_or_blank_name_or_an_unreadable_body(String body) throws Exception {
        perform(USER_ID, body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")));

        verifyNoInteractions(useCase);
    }

    @Test
    void rejects_a_name_longer_than_100_characters_without_echoing_it() throws Exception {
        String tooLong = "x".repeat(101);

        perform(USER_ID, "{\"firstName\":\"" + tooLong + "\",\"lastName\":\"Hopper\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")))
            .andExpect(content().string(not(containsString(tooLong))));

        verifyNoInteractions(useCase);
    }

    @Test
    void accepts_names_of_exactly_100_characters() throws Exception {
        String max = "x".repeat(100);
        when(useCase.updateProfile(any())).thenReturn(new UserSummary(
            USER_ID.toString(), "a@example.com", max, max, Role.STUDENT, UserStatus.ACTIVE, false, Instant.now()
        ));

        perform(USER_ID, "{\"firstName\":\"" + max + "\",\"lastName\":\"" + max + "\"}")
            .andExpect(status().isOk());
    }

    @Test
    void rejects_a_user_id_that_is_not_a_uuid() throws Exception {
        perform("not-a-uuid", "{\"firstName\":\"Grace\",\"lastName\":\"Hopper\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")));

        verifyNoInteractions(useCase);
    }

    @Test
    void an_unknown_user_is_404() throws Exception {
        when(useCase.updateProfile(any())).thenThrow(new UserNotFoundException(UserId.of(USER_ID)));

        perform(USER_ID, "{\"firstName\":\"Grace\",\"lastName\":\"Hopper\"}")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code", is("USER_NOT_FOUND")));
    }

    @Test
    void a_demo_account_is_409_user_is_demo_with_a_message_about_the_name() throws Exception {
        when(useCase.updateProfile(any())).thenThrow(new DemoUserProfileNotEditableException());

        perform(USER_ID, "{\"firstName\":\"Grace\",\"lastName\":\"Hopper\"}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code", is("USER_IS_DEMO")))
            .andExpect(jsonPath("$.detail", is("Las cuentas de demostración no admiten cambiar el nombre.")));
    }

    @Test
    void a_domain_rejection_of_the_names_is_a_400() throws Exception {
        when(useCase.updateProfile(any())).thenThrow(new IllegalArgumentException("First name is required"));

        perform(USER_ID, "{\"firstName\":\"Grace\",\"lastName\":\"Hopper\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")));
    }
}
