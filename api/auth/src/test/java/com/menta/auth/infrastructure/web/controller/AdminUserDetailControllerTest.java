package com.menta.auth.infrastructure.web.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.menta.auth.application.dto.AdminUserDetail;
import com.menta.auth.application.dto.AdminUserHistoryEntry;
import com.menta.auth.application.port.in.GetAdminUserDetailUseCase;
import com.menta.auth.domain.exception.UserNotFoundException;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.UserId;
import com.menta.auth.domain.model.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** MockMvc slice for {@code GET /api/v1/admin/users/{userId}} (#911); the ADMIN gate is {@code SecurityConfig}'s. */
class AdminUserDetailControllerTest {

    private static final UUID USER_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

    private GetAdminUserDetailUseCase useCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        useCase = mock(GetAdminUserDetailUseCase.class);
        JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminUserDetailController(useCase))
            .setControllerAdvice(new AdminUserExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();
    }

    @Test
    void returns_the_account_and_its_history_never_cached_and_without_credentials_or_ids() throws Exception {
        when(useCase.get(USER_ID)).thenReturn(new AdminUserDetail(USER_ID.toString(), "ada@example.com", "Ada",
            "Lovelace", Role.STUDENT, UserStatus.PENDING_ACTIVATION, false, true,
            Instant.parse("2026-10-01T09:30:00Z"), List.of(
                new AdminUserHistoryEntry("PASSWORD_RESET_ISSUED", null, "LINK:ACTIVATION", "root@example.com",
                    Instant.parse("2026-12-13T15:00:00Z")),
                new AdminUserHistoryEntry("ROLE_CHANGED", "STUDENT", "INSTRUCTOR", null,
                    Instant.parse("2026-12-12T15:00:00Z")))));

        mockMvc.perform(get("/api/v1/admin/users/{userId}", USER_ID))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.id", is(USER_ID.toString())))
            .andExpect(jsonPath("$.email", is("ada@example.com")))
            .andExpect(jsonPath("$.status", is("PENDING_ACTIVATION")))
            .andExpect(jsonPath("$.demo", is(false)))
            .andExpect(jsonPath("$.mustSetPassword", is(true)))
            .andExpect(jsonPath("$.createdAt", is("2026-10-01T09:30:00Z")))
            .andExpect(jsonPath("$.history", hasSize(2)))
            .andExpect(jsonPath("$.history[0].action", is("PASSWORD_RESET_ISSUED")))
            .andExpect(jsonPath("$.history[0].previousValue", nullValue()))
            .andExpect(jsonPath("$.history[0].newValue", is("LINK:ACTIVATION")))
            .andExpect(jsonPath("$.history[0].actorEmail", is("root@example.com")))
            .andExpect(jsonPath("$.history[0].occurredAt", is("2026-12-13T15:00:00Z")))
            .andExpect(jsonPath("$.history[1].actorEmail", nullValue()))
            .andExpect(jsonPath("$.history[0].actorId").doesNotExist())
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.tokenVersion").doesNotExist());
    }

    @Test
    void an_unknown_user_is_404_user_not_found() throws Exception {
        when(useCase.get(USER_ID)).thenThrow(new UserNotFoundException(UserId.of(USER_ID)));

        mockMvc.perform(get("/api/v1/admin/users/{userId}", USER_ID))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code", is("USER_NOT_FOUND")));
    }

    @Test
    void an_id_that_is_not_a_uuid_is_400() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users/{userId}", "not-a-uuid"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code", is("INVALID_REQUEST")));

        verifyNoInteractions(useCase);
    }
}
