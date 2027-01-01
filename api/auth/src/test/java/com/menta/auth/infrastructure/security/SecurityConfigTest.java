package com.menta.auth.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

class SecurityConfigTest {

    private AnnotationConfigApplicationContext context;
    private AnnotationConfigWebApplicationContext webContext;

    @AfterEach
    void closeContext() {
        if (context != null) {
            context.close();
        }
        if (webContext != null) {
            webContext.close();
        }
    }

    /**
     * A minimal, request-dispatching Spring Security context: the real filter chain runs, but
     * no controller is mapped — a request the chain <em>permits</em> reaches an unmatched
     * handler and gets {@code 404}, while a request the chain <em>denies</em> never reaches that
     * far and gets {@code 401}/{@code 403}. That distinction is exactly what lets these tests
     * regression-test {@code SecurityConfig}'s matchers without standing up real controllers.
     */
    private MockMvc buildSecurityFilterChainMockMvc() {
        webContext = new AnnotationConfigWebApplicationContext();
        webContext.setServletContext(new MockServletContext());
        webContext.register(SecurityConfig.class, TestSupportConfig.class);
        webContext.refresh();
        return MockMvcBuilders.webAppContextSetup(webContext)
            .apply(SecurityMockMvcConfigurers.springSecurity())
            .build();
    }

    /**
     * US-BILLING-011, #130 (A7). Before this rule existed, this path fell through to
     * {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped paths by
     * default (see the class Javadoc) — an unauthenticated caller would NOT have been rejected
     * here.
     */
    @Test
    void an_unauthenticated_delete_of_the_own_subscription_cancellation_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(delete("/api/v1/billing/subscriptions/me"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * US-BILLING-004, #32. Before this rule existed, both GET routes fell through to
     * {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped paths by
     * default — an unauthenticated caller reached the controller with a {@code null}
     * {@code Authentication} instead of being rejected here, surfaced end-to-end by
     * {@code SubscriptionStatusIntegrationTest}.
     */
    @Test
    void an_unauthenticated_get_of_the_current_subscription_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/billing/subscriptions/me"))
            .andExpect(status().isUnauthorized());
    }

    /** Same rule, the history path — a different endpoint than {@code /me}, same matcher. */
    @Test
    void an_unauthenticated_get_of_the_subscription_history_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/billing/subscriptions/me/history"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #39, US-PHYSICAL-002, design C7. Before this matcher existed, this path fell through to
     * {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped paths by
     * default (see the class Javadoc) — an anonymous caller would NOT have been rejected here.
     */
    @Test
    void an_unauthenticated_get_of_the_self_attendance_history_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/physical/attendance/me").param("month", "2026-09"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #39, US-PHYSICAL-002 P2, design C7. Before this matcher existed, this path fell through to
     * {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped paths by
     * default (see the class Javadoc) — an anonymous caller would NOT have been rejected here.
     */
    @Test
    void an_unauthenticated_get_of_the_elevated_attendance_history_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(
            "/api/v1/admin/physical/attendance/00000000-0000-0000-0000-000000000001"
        ).param("month", "2026-09"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #39, US-PHYSICAL-002 P2, design C7/R8. Confirms the elevated matcher's role set does NOT
     * include STUDENT — a {@code hasAnyRole("ADMIN","INSTRUCTOR")} rule rejects it with
     * {@code 403}, never a {@code 401} (the caller IS authenticated) nor a silent pass-through.
     */
    @Test
    void an_authenticated_student_get_of_the_elevated_attendance_history_route_is_forbidden() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(
            "/api/v1/admin/physical/attendance/00000000-0000-0000-0000-000000000001"
        ).param("month", "2026-09").with(user("student").roles("STUDENT")))
            .andExpect(status().isForbidden());
    }

    /**
     * #39, US-PHYSICAL-002 P2, design C7 — the ordering regression this matcher exists to
     * prevent: pins that {@code INSTRUCTOR} reaches the (unmapped) dispatcher, NOT {@code 403}.
     * A future reorder that drops back to the generic {@code /api/v1/admin/**} →
     * {@code hasRole("ADMIN")} rule (which would 403 every instructor) fails THIS test instead
     * of silently locking out every instructor in production.
     */
    @Test
    void an_authenticated_instructor_get_of_the_elevated_attendance_history_route_passes_the_security_layer()
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(
            "/api/v1/admin/physical/attendance/00000000-0000-0000-0000-000000000001"
        ).param("month", "2026-09").with(user("instructor").roles("INSTRUCTOR")))
            .andExpect(status().isNotFound());
    }

    /** Same ordering guarantee, confirmed from the other admitted role: ADMIN also passes through. */
    @Test
    void an_authenticated_admin_get_of_the_elevated_attendance_history_route_passes_the_security_layer()
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(
            "/api/v1/admin/physical/attendance/00000000-0000-0000-0000-000000000001"
        ).param("month", "2026-09").with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    /**
     * #356. Before this matcher existed, this path fell through to
     * {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped paths by
     * default (see the class Javadoc) — an anonymous caller would NOT have been rejected here.
     */
    @Test
    void an_unauthenticated_get_of_the_own_physical_sessions_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/physical/sessions/me"))
            .andExpect(status().isUnauthorized());
    }

    /** #356. The listing is the student's own: STUDENT reaches the (unmapped) dispatcher, not 401/403. */
    @Test
    void an_authenticated_student_get_of_the_own_physical_sessions_route_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/physical/sessions/me").with(user("student").roles("STUDENT")))
            .andExpect(status().isNotFound());
    }

    /** #356. Every other role is authenticated but not allowed: {@code 403}, never {@code 401}. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "RECEPTIONIST"})
    void an_authenticated_non_student_get_of_the_own_physical_sessions_route_is_forbidden(String role)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/physical/sessions/me").with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    /**
     * #749. Before this matcher existed, this path fell through to
     * {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped paths by
     * default (see the class Javadoc) — an anonymous caller would NOT have been rejected here.
     */
    @Test
    void an_unauthenticated_get_of_the_own_account_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/users/me"))
            .andExpect(status().isUnauthorized());
    }

    /** #749. Every role reads its own account: all four reach the (unmapped) dispatcher, never 401/403. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void an_authenticated_get_of_the_own_account_route_passes_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/users/me").with(user("someone").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #355. The staff day listing is not public: an anonymous caller gets {@code 401}. */
    @Test
    void an_unauthenticated_get_of_the_staff_sessions_by_date_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(STAFF_SESSIONS_URL).param("date", "2026-10-10"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #355. ADMIN, INSTRUCTOR and RECEPTIONIST reach the (unmapped) dispatcher. Before the dedicated
     * matcher, the {@code /api/v1/admin/physical/sessions/**} rule admitted only the first two.
     */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "RECEPTIONIST"})
    void a_staff_role_get_of_the_staff_sessions_by_date_route_passes_the_security_layer(String role)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(STAFF_SESSIONS_URL).param("date", "2026-10-10").with(user("staff").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #355. A student is authenticated but not staff: {@code 403}, never {@code 401}. */
    @Test
    void an_authenticated_student_get_of_the_staff_sessions_by_date_route_is_forbidden() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(STAFF_SESSIONS_URL).param("date", "2026-10-10").with(user("student").roles("STUDENT")))
            .andExpect(status().isForbidden());
    }

    /**
     * #355. The exact-path GET matcher of the listing must not widen the rest of
     * {@code /admin/physical/sessions/**}: reception still cannot touch a single session, and the roster
     * matcher is not a prefix either (nothing below or beside it opens).
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "/api/v1/admin/physical/sessions/00000000-0000-0000-0000-000000000001",
        "/api/v1/admin/physical/sessions/00000000-0000-0000-0000-000000000001/roster/extra",
        "/api/v1/admin/physical/sessions/00000000-0000-0000-0000-000000000001/other",
        "/api/v1/admin/physical/sessions/00000000-0000-0000-0000-000000000001/x/roster",
        "/api/v1/admin/physical/sessions/"
    })
    void a_receptionist_get_below_the_staff_sessions_route_is_still_forbidden(String url) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(url).with(user("reception").roles("RECEPTIONIST")))
            .andExpect(status().isForbidden());
    }

    private static final String VIDEO_LISTING_URL = "/api/v1/admin/virtual/videos";

    /** #840. The video listing is not public: an anonymous caller gets {@code 401}. */
    @Test
    void an_unauthenticated_get_of_the_video_listing_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(VIDEO_LISTING_URL)).andExpect(status().isUnauthorized());
    }

    /** #840. ADMIN and INSTRUCTOR reach the (unmapped) dispatcher; which videos each sees is the use case's call. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    void admin_and_instructor_get_of_the_video_listing_pass_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(VIDEO_LISTING_URL).with(user("staff").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #840. Students and reception are authenticated but not video managers: {@code 403}. */
    @ParameterizedTest
    @ValueSource(strings = {"STUDENT", "RECEPTIONIST"})
    void other_roles_get_of_the_video_listing_are_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(VIDEO_LISTING_URL).with(user("other").roles(role)))
            .andExpect(status().isForbidden());
    }

    /**
     * #841. Of the video writes only the rename ({@code PUT /videos/{videoId}}) is opened to INSTRUCTOR (which videos
     * they may rename is the use case's call). Any other method on the prefix keeps the generic
     * {@code /api/v1/admin/**} rule, ADMIN only.
     */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PATCH"})
    void an_instructor_other_write_to_the_video_routes_is_forbidden(String method) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(request(HttpMethod.valueOf(method), VIDEO_LISTING_URL + "/some-guid")
                .with(user("teacher").roles("INSTRUCTOR")))
            .andExpect(status().isForbidden());
        mockMvc.perform(request(HttpMethod.valueOf(method), VIDEO_LISTING_URL + "/some-guid")
                .with(user("boss").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    private static final String VIDEO_PREVIEW_URL = VIDEO_LISTING_URL + "/some-guid/stream";

    /** #864. The preview URL of a video is not public: an anonymous caller gets {@code 401}. */
    @Test
    void an_unauthenticated_get_of_the_video_preview_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(VIDEO_PREVIEW_URL)).andExpect(status().isUnauthorized());
    }

    /** #864. ADMIN and INSTRUCTOR reach the (unmapped) dispatcher; the preview applies to any video of the library. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    void admin_and_instructor_get_of_the_video_preview_pass_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(VIDEO_PREVIEW_URL).with(user("staff").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #864. Students and reception are not video managers: {@code 403} on the preview. */
    @ParameterizedTest
    @ValueSource(strings = {"STUDENT", "RECEPTIONIST"})
    void other_roles_get_of_the_video_preview_are_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(VIDEO_PREVIEW_URL).with(user("other").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #864. Only the GET of the preview is opened to INSTRUCTOR: any other method on that path stays ADMIN-only. */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void an_instructor_other_methods_on_the_video_preview_path_are_forbidden(String method) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(request(HttpMethod.valueOf(method), VIDEO_PREVIEW_URL)
                .with(user("teacher").roles("INSTRUCTOR")))
            .andExpect(status().isForbidden());
    }

    /** #841. The rename is not public: an anonymous caller gets {@code 401}. */
    @Test
    void an_unauthenticated_rename_of_a_video_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(put(VIDEO_LISTING_URL + "/some-guid")).andExpect(status().isUnauthorized());
    }

    /** #841. ADMIN and INSTRUCTOR reach the (unmapped) dispatcher for the rename. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    void admin_and_instructor_rename_of_a_video_passes_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(put(VIDEO_LISTING_URL + "/some-guid").with(user("staff").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #841. Students and reception are not video managers: {@code 403} on the rename. */
    @ParameterizedTest
    @ValueSource(strings = {"STUDENT", "RECEPTIONIST"})
    void other_roles_rename_of_a_video_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(put(VIDEO_LISTING_URL + "/some-guid").with(user("other").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #841. The delete is not public: an anonymous caller gets {@code 401}. */
    @Test
    void an_unauthenticated_delete_of_a_video_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(delete(VIDEO_LISTING_URL + "/some-guid")).andExpect(status().isUnauthorized());
    }

    /** #841. Only ADMIN deletes a video (decision of #832, option A): an INSTRUCTOR always gets {@code 403}. */
    @Test
    void admin_delete_of_a_video_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(delete(VIDEO_LISTING_URL + "/some-guid").with(user("boss").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void every_non_admin_delete_of_a_video_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(delete(VIDEO_LISTING_URL + "/some-guid").with(user("other").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #841. The instructor rule is exactly one segment: the collection itself and deeper paths stay ADMIN only. */
    @ParameterizedTest
    @ValueSource(strings = {"", "/a/b"})
    void an_instructor_put_outside_the_single_video_route_is_forbidden(String suffix) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(put(VIDEO_LISTING_URL + suffix).with(user("teacher").roles("INSTRUCTOR")))
            .andExpect(status().isForbidden());
    }

    /** #355. The roster is not public: an anonymous caller gets {@code 401}. */
    @Test
    void an_unauthenticated_get_of_the_session_roster_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(STAFF_SESSION_ROSTER_URL))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #355. ADMIN, INSTRUCTOR and RECEPTIONIST reach the (unmapped) dispatcher. Before the dedicated
     * matcher, the {@code /api/v1/admin/physical/sessions/**} rule admitted only the first two.
     */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "RECEPTIONIST"})
    void a_staff_role_get_of_the_session_roster_route_passes_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(STAFF_SESSION_ROSTER_URL).with(user("staff").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #355. A student is authenticated but not staff: {@code 403}, never {@code 401}. */
    @Test
    void an_authenticated_student_get_of_the_session_roster_route_is_forbidden() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(STAFF_SESSION_ROSTER_URL).with(user("student").roles("STUDENT")))
            .andExpect(status().isForbidden());
    }

    /**
     * #355. Only {@code GET} of the roster was opened to reception: any other method on that exact path keeps
     * the {@code /sessions/**} rule, ADMIN or INSTRUCTOR.
     */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void a_receptionist_write_to_the_session_roster_route_is_still_forbidden(String method) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(request(HttpMethod.valueOf(method), STAFF_SESSION_ROSTER_URL)
                .with(user("reception").roles("RECEPTIONIST")))
            .andExpect(status().isForbidden());
    }

    /** #355. The roster rule did not narrow the others: ADMIN and INSTRUCTOR keep the rest of the sessions. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    void a_session_manager_post_to_the_session_roster_route_still_passes_the_security_layer(String role)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(STAFF_SESSION_ROSTER_URL).with(user("manager").roles(role)))
            .andExpect(status().isNotFound());
    }

    /** #355. Only {@code GET} was opened: any other method on the exact path keeps ADMIN or INSTRUCTOR. */
    @Test
    void a_receptionist_post_of_the_staff_sessions_route_is_still_forbidden() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(STAFF_SESSIONS_URL).with(user("reception").roles("RECEPTIONIST")))
            .andExpect(status().isForbidden());
    }

    /** #355. The session PATCH keeps its authorization: reception (and students) cannot reschedule or cancel. */
    @ParameterizedTest
    @ValueSource(strings = {"RECEPTIONIST", "STUDENT"})
    void a_non_staff_manager_patch_of_a_physical_session_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(patch(STAFF_SESSION_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #355. The session PATCH stays open to ADMIN and INSTRUCTOR (it reaches the unmapped dispatcher). */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR"})
    void a_session_manager_patch_of_a_physical_session_passes_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(patch(STAFF_SESSION_URL).with(user("manager").roles(role)))
            .andExpect(status().isNotFound());
    }

    /**
     * Confirms the admin cancellation route needs no new matcher: the existing generic
     * {@code /api/v1/admin/**} → {@code hasRole("ADMIN")} rule already rejects a non-admin.
     */
    @Test
    void an_authenticated_non_admin_delete_of_the_admin_cancellation_route_is_forbidden() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(delete(
            "/api/v1/admin/billing/subscriptions/00000000-0000-0000-0000-000000000001"
        ).with(user("student").roles("STUDENT")))
            .andExpect(status().isForbidden());
    }

    /** The admin route is not denied outright for an actual admin — it reaches the (unmapped) dispatcher instead. */
    @Test
    void an_authenticated_admin_delete_of_the_admin_cancellation_route_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(delete(
            "/api/v1/admin/billing/subscriptions/00000000-0000-0000-0000-000000000001"
        ).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    private static final String STAFF_SESSIONS_URL = "/api/v1/admin/physical/sessions";
    private static final String STAFF_SESSION_URL =
        "/api/v1/admin/physical/sessions/00000000-0000-0000-0000-000000000001";
    private static final String STAFF_SESSION_ROSTER_URL = STAFF_SESSION_URL + "/roster";
    private static final String ADMIN_USERS_URL = "/api/v1/admin/users";
    private static final String ADMIN_USER_ROLE_URL =
        "/api/v1/admin/users/00000000-0000-0000-0000-000000000001/role";
    private static final String ADMIN_USER_DETAIL_URL =
        "/api/v1/admin/users/00000000-0000-0000-0000-000000000001";
    private static final String ADMIN_USER_PROFILE_URL =
        "/api/v1/admin/users/00000000-0000-0000-0000-000000000001/profile";
    private static final String ADMIN_USER_PASSWORD_RESET_URL =
        "/api/v1/admin/users/00000000-0000-0000-0000-000000000001/password-reset";

    /**
     * #378. The user administration routes need no new matcher: the generic {@code /api/v1/admin/**} rule
     * already requires ADMIN. These tests pin it, because granting any other role here would let it promote
     * itself to ADMIN.
     */
    @Test
    void an_unauthenticated_get_of_the_admin_user_listing_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_USERS_URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void an_unauthenticated_patch_of_the_admin_user_role_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(patch(ADMIN_USER_ROLE_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void a_non_admin_get_of_the_admin_user_listing_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_USERS_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void a_non_admin_patch_of_the_admin_user_role_route_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(patch(ADMIN_USER_ROLE_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void an_unauthenticated_post_of_the_admin_user_creation_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_USERS_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void a_non_admin_post_of_the_admin_user_creation_route_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_USERS_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #911: the detail of an account holds the personal data and history of a third person. */
    @Test
    void an_unauthenticated_get_of_the_admin_user_detail_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_USER_DETAIL_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void a_non_admin_get_of_the_admin_user_detail_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_USER_DETAIL_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #911: issuing a password reset for another user is as sensitive as changing their role. */
    @Test
    void an_unauthenticated_post_of_the_admin_password_reset_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_USER_PASSWORD_RESET_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void a_non_admin_post_of_the_admin_password_reset_route_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_USER_PASSWORD_RESET_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    /** #917: changing the name of another user is as sensitive as changing their role. */
    @Test
    void an_unauthenticated_patch_of_the_admin_user_profile_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(patch(ADMIN_USER_PROFILE_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void a_non_admin_patch_of_the_admin_user_profile_route_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(patch(ADMIN_USER_PROFILE_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void an_admin_reaches_the_admin_user_routes_past_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_USERS_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
        mockMvc.perform(post(ADMIN_USERS_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
        mockMvc.perform(patch(ADMIN_USER_ROLE_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
        mockMvc.perform(post(ADMIN_USER_PASSWORD_RESET_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
        mockMvc.perform(patch(ADMIN_USER_PROFILE_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
        mockMvc.perform(get(ADMIN_USER_DETAIL_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    /**
     * US-BILLING-012 (#131), Phase 4 — confirms the trial-grant route also needs no new matcher:
     * it is covered by the same generic {@code /api/v1/admin/**} → {@code hasRole("ADMIN")} rule.
     */
    @Test
    void an_authenticated_non_admin_post_of_the_trial_grant_route_is_forbidden() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/admin/billing/subscriptions/trial")
            .with(user("student").roles("STUDENT")))
            .andExpect(status().isForbidden());
    }

    /** The trial-grant route is not denied outright for an actual admin — same shape as cancellation above. */
    @Test
    void an_authenticated_admin_post_of_the_trial_grant_route_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/admin/billing/subscriptions/trial")
            .with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    private static final String ADMIN_SUBSCRIPTIONS_URL =
        "/api/v1/admin/billing/subscriptions?userId=00000000-0000-0000-0000-000000000001";

    /**
     * #371. Listing another user's subscriptions needs no new matcher: the generic {@code
     * /api/v1/admin/**} rule already requires ADMIN. Pinned here because an unmapped path would
     * otherwise fall through to {@code anyRequest()}'s permissive grant.
     */
    @Test
    void an_unauthenticated_get_of_the_admin_subscription_listing_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_SUBSCRIPTIONS_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"STUDENT", "INSTRUCTOR", "RECEPTIONIST"})
    void a_non_admin_get_of_the_admin_subscription_listing_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_SUBSCRIPTIONS_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void an_admin_get_of_the_admin_subscription_listing_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(ADMIN_SUBSCRIPTIONS_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    private static final String ADMIN_PLANS_URL = "/api/v1/admin/billing/plans";

    /**
     * #762. Creating a billing plan needs no new matcher: the generic {@code /api/v1/admin/**} rule
     * already requires ADMIN, declared before {@code anyRequest()}. These tests pin it, because an
     * unmapped path would otherwise fall through to {@code anyRequest()}'s permissive grant.
     */
    @Test
    void an_unauthenticated_post_of_the_admin_plan_creation_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_PLANS_URL)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"STUDENT", "INSTRUCTOR", "RECEPTIONIST"})
    void a_non_admin_post_of_the_admin_plan_creation_route_is_forbidden(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_PLANS_URL).with(user("someone").roles(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void an_admin_post_of_the_admin_plan_creation_route_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(ADMIN_PLANS_URL).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    /**
     * #52, US-VIRTUAL-005 (Slice 1). Before this matcher existed, {@code
     * /api/v1/virtual/lessons/**} was granted by {@code permitAll()} with no
     * {@code HttpMethod} restriction (see the class Javadoc), so this write
     * endpoint was anonymously reachable.
     */
    @Test
    void an_unauthenticated_put_of_the_lesson_progress_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(put("/api/v1/virtual/lessons/00000000-0000-0000-0000-000000000001/progress"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #52, US-VIRTUAL-005 (Slice 1). Same {@code permitAll()} wildcard as the
     * PUT case above also covered this GET before this matcher existed.
     */
    @Test
    void an_unauthenticated_get_of_the_lesson_progress_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/virtual/lessons/00000000-0000-0000-0000-000000000001/progress"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #52, US-VIRTUAL-005 (Slice 1). Same {@code permitAll()} wildcard as the
     * PUT case above also covered this POST before this matcher existed.
     */
    @Test
    void an_unauthenticated_post_of_the_lesson_complete_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/virtual/lessons/00000000-0000-0000-0000-000000000001/complete"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #52, US-VIRTUAL-005 (Slice 1). Before this matcher existed, this path
     * had no matcher at all and fell through to {@code
     * anyRequest().access(roleAuthorizationManager)}, whose own fall-through
     * semantics grant unmapped paths regardless of authentication.
     */
    @Test
    void an_unauthenticated_get_of_the_course_progress_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/virtual/courses/00000000-0000-0000-0000-000000000001/progress"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #765. The student's in-progress courses come from the JWT principal. Before this matcher
     * existed the path was unmapped (the {@code /courses/*}{@code /progress} rule above never
     * matches it: its last segment is {@code in-progress}, not {@code progress}) and fell
     * through to {@code anyRequest().access(roleAuthorizationManager)}, which grants unmapped
     * paths even to an anonymous caller.
     */
    @Test
    void an_unauthenticated_get_of_the_in_progress_courses_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/virtual/courses/me/in-progress"))
            .andExpect(status().isUnauthorized());
    }

    /** #765. Every role lists its own in-progress courses: all four reach the (unmapped) dispatcher. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void an_authenticated_get_of_the_in_progress_courses_route_passes_the_security_layer(String role)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/virtual/courses/me/in-progress").with(user("someone").roles(role)))
            .andExpect(status().isNotFound());
    }

    /**
     * #41, US-PHYSICAL-004. Before this matcher existed, this path had no
     * matcher at all and fell through to {@code
     * anyRequest().access(roleAuthorizationManager)}, whose own fall-through
     * semantics grant unmapped paths regardless of authentication (see this
     * class's other tests for the same shape, e.g. #32's GET
     * /subscriptions/me above) — demonstrated for real here rather than
     * assumed, per the #32 precedent where the documentation had drifted
     * from the actual filter-chain behaviour.
     */
    @Test
    void an_unauthenticated_post_of_the_physical_purchases_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/billing/physical/purchases"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #31, US-BILLING-003 (design C8). Before this matcher existed, this path had no matcher at
     * all and fell through to {@code anyRequest().access(roleAuthorizationManager)}, whose own
     * fall-through semantics grant unmapped paths regardless of authentication.
     */
    @Test
    void an_unauthenticated_post_of_the_proof_upload_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/billing/payments/00000000-0000-0000-0000-000000000001/proof"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * Regression (design C8): the new method-scoped {@code .../*\/proof} matcher must never
     * shadow the pre-existing {@code permitAll} webhook path. A 404 (unmapped dispatcher reached)
     * proves the request passed the security layer, unlike the 401 above.
     */
    @Test
    void the_mercadopago_webhook_route_stays_permit_all() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/billing/payments/mercadopago/webhook"))
            .andExpect(status().isNotFound());
    }

    /**
     * #767. The student's own payments come from the JWT principal. {@code /me} is a single path
     * segment after {@code payments}, so the {@code GET .../payments/*} rule already gates it:
     * this pins that an anonymous caller is still rejected instead of reaching {@code
     * anyRequest()}'s permissive grant.
     */
    @Test
    void an_unauthenticated_get_of_the_own_payments_route_is_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/billing/payments/me"))
            .andExpect(status().isUnauthorized());
    }

    /** #767. Every role lists its own payments: all four reach the (unmapped) dispatcher. */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "INSTRUCTOR", "STUDENT", "RECEPTIONIST"})
    void an_authenticated_get_of_the_own_payments_route_passes_the_security_layer(String role) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/billing/payments/me").with(user("someone").roles(role)))
            .andExpect(status().isNotFound());
    }

    // --- #33, US-BILLING-005 (design C6): the signed-token proof-viewer matcher ---

    /**
     * Before this matcher existed, {@code GET .../{paymentId}/proof} had no matcher at all and fell
     * through to {@code anyRequest().access(roleAuthorizationManager)}'s permissive default grant —
     * the proposal's #1 risk. An anonymous caller now passes the security layer entirely (reaches
     * the unmapped dispatcher, {@code 404}, since no controller bean is registered in this minimal
     * context) rather than 401/403, proving the new rule is a real {@code permitAll}, not an
     * accidental fallthrough.
     */
    @Test
    void an_anonymous_get_of_the_proof_viewer_route_passes_the_security_layer() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(
            "/api/v1/billing/payments/00000000-0000-0000-0000-000000000001/proof"
        )).andExpect(status().isNotFound());
    }

    /**
     * Regression for design C6's non-overlap table: the new two-segment matcher must never widen
     * the existing single-segment {@code GET .../{paymentId}} rule, which stays {@code
     * authenticated()}. An anonymous caller on the payment-detail path (no {@code /proof} suffix)
     * is still rejected with {@code 401}.
     */
    @Test
    void an_anonymous_get_of_the_payment_detail_route_is_still_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get(
            "/api/v1/billing/payments/00000000-0000-0000-0000-000000000001"
        )).andExpect(status().isUnauthorized());
    }

    /**
     * Regression for design C6's non-overlap table: the new {@code GET .../proof} matcher must
     * never shadow the existing {@code POST .../proof} rule, which stays {@code authenticated()} —
     * Spring Security matches per {@link HttpMethod}, so the two coexist on the same path.
     */
    @Test
    void an_anonymous_post_of_the_proof_upload_route_is_still_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post(
            "/api/v1/billing/payments/00000000-0000-0000-0000-000000000001/proof"
        )).andExpect(status().isUnauthorized());
    }

    /**
     * Regression for design C6's non-overlap table: the new matcher must never shadow the
     * pre-existing {@code permitAll} webhook path — different final path segment ({@code webhook}
     * vs. {@code proof}), so a caller can never mistake one for the other regardless of
     * declaration order.
     */
    @Test
    void the_mercadopago_webhook_route_stays_permit_all_alongside_the_proof_viewer_matcher() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(post("/api/v1/billing/payments/mercadopago/webhook"))
            .andExpect(status().isNotFound());
    }

    /**
     * Regression for design C6's non-overlap table: the new matcher's prefix is {@code
     * /api/v1/billing/payments/**}, never {@code /api/v1/admin/**} — an anonymous caller on the
     * admin surface is still rejected the same way it always was.
     */
    @Test
    void an_anonymous_get_of_the_admin_payments_route_is_still_rejected() throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(get("/api/v1/admin/billing/payments"))
            .andExpect(status().isUnauthorized());
    }

    /**
     * #44, US-PHYSICAL-007, design C7. The five device-registry paths, matching the controller's
     * table exactly. {@code {deviceId}} is a fixed placeholder UUID — these are security-layer
     * cases, so the value never needs to resolve to a real device (the request never reaches the
     * dispatcher for a denied caller, and reaches an unmapped one for an admitted caller since no
     * controller bean is registered in this minimal context).
     */
    private static Stream<Arguments> deviceEndpoints() {
        String deviceId = "00000000-0000-0000-0000-000000000001";
        return Stream.of(
            Arguments.of(HttpMethod.POST, "/api/v1/admin/physical/devices"),
            Arguments.of(HttpMethod.GET, "/api/v1/admin/physical/devices/" + deviceId),
            Arguments.of(HttpMethod.POST, "/api/v1/admin/physical/devices/" + deviceId + "/rotate-secret"),
            Arguments.of(HttpMethod.POST, "/api/v1/admin/physical/devices/" + deviceId + "/revoke"),
            Arguments.of(HttpMethod.GET, "/api/v1/admin/physical/devices")
        );
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder requestFor(
        HttpMethod method, String path
    ) {
        return method == HttpMethod.GET ? get(path) : post(path);
    }

    /**
     * #44, US-PHYSICAL-007, design C7/R6. Before this matcher existed, every one of these paths
     * fell through to {@code anyRequest().access(roleAuthorizationManager)}, whose fall-through
     * semantics grant unmapped paths regardless of authentication.
     */
    @ParameterizedTest(name = "an anonymous caller on {0} {1} is rejected with 401")
    @MethodSource("deviceEndpoints")
    void an_anonymous_caller_on_a_device_route_is_rejected_with_401(HttpMethod method, String path)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(requestFor(method, path)).andExpect(status().isUnauthorized());
    }

    /**
     * #44, US-PHYSICAL-007, design C7/R6. Unlike {@code /courses/**}/{@code /sessions/**}, the
     * device matcher is {@code hasRole("ADMIN")} only — no {@code hasAnyRole("ADMIN",
     * "INSTRUCTOR")} — because a device fleet has no per-course ownership concept.
     */
    @ParameterizedTest(name = "an authenticated STUDENT on {0} {1} is forbidden")
    @MethodSource("deviceEndpoints")
    void an_authenticated_student_on_a_device_route_is_forbidden(HttpMethod method, String path) throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(requestFor(method, path).with(user("student").roles("STUDENT")))
            .andExpect(status().isForbidden());
    }

    /**
     * #44, US-PHYSICAL-007, design C7/R6 — the same rejection extends to INSTRUCTOR, deliberately:
     * this is the one regression this matcher exists to pin, since {@code hasAnyRole("ADMIN",
     * "INSTRUCTOR")} is the mistake #42/#43's matchers would invite by analogy.
     */
    @ParameterizedTest(name = "an authenticated INSTRUCTOR on {0} {1} is forbidden")
    @MethodSource("deviceEndpoints")
    void an_authenticated_instructor_on_a_device_route_is_forbidden(HttpMethod method, String path)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(requestFor(method, path).with(user("instructor").roles("INSTRUCTOR")))
            .andExpect(status().isForbidden());
    }

    /**
     * The other side of the same ordering guarantee: an ADMIN passes the security layer (reaches
     * the unmapped dispatcher, {@code 404}, since no controller bean exists in this minimal
     * context) rather than being rejected.
     */
    @ParameterizedTest(name = "an authenticated ADMIN on {0} {1} passes the security layer")
    @MethodSource("deviceEndpoints")
    void an_authenticated_admin_on_a_device_route_passes_the_security_layer(HttpMethod method, String path)
        throws Exception {
        MockMvc mockMvc = buildSecurityFilterChainMockMvc();

        mockMvc.perform(requestFor(method, path).with(user("admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
    }

    @Test
    void constructs_the_configuration_instance() {
        assertThat(new SecurityConfig()).isNotNull();
    }

    @Test
    void wires_the_role_authorization_manager_bean() {
        SecurityConfig config = new SecurityConfig();

        RoleAuthorizationManager manager = config.roleAuthorizationManager();

        assertThat(manager).isNotNull();
    }

    @Test
    void wires_the_user_details_service_bean() {
        SecurityConfig config = new SecurityConfig();

        UserDetailsService service = config.userDetailsService();

        assertThat(service).isInstanceOf(InMemoryUserDetailsManager.class);
    }

    @Test
    void builds_the_security_filter_chain_bean_via_a_minimal_spring_security_context() {
        context = new AnnotationConfigApplicationContext(SecurityConfig.class, TestSupportConfig.class);

        SecurityFilterChain chain = context.getBean(SecurityFilterChain.class);

        assertThat(chain).isNotNull();
        assertThat(chain.getFilters()).isNotEmpty();
    }

    @Configuration
    static class TestSupportConfig {

        /**
         * A no-op-authentication pass-through: it never sets a {@code SecurityContext}, so a
         * request with no explicit {@code with(user(...))} reaches the authorization rules as
         * anonymous — exactly {@code JwtAuthenticationFilter}'s real behavior for a request with
         * no Bearer token. Without forwarding to {@code chain}, the mock's default no-op {@code
         * doFilter} would silently swallow every request instead of letting it reach the rest of
         * the chain.
         */
        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter()
            throws jakarta.servlet.ServletException, java.io.IOException {
            JwtAuthenticationFilter filter = mock(JwtAuthenticationFilter.class);
            doAnswer(invocation -> {
                ServletRequest request = invocation.getArgument(0);
                ServletResponse response = invocation.getArgument(1);
                FilterChain chain = invocation.getArgument(2);
                chain.doFilter(request, response);
                return null;
            }).when(filter).doFilter(
                ArgumentMatchers.any(ServletRequest.class), ArgumentMatchers.any(ServletResponse.class),
                ArgumentMatchers.any(FilterChain.class)
            );
            return filter;
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        /**
         * Spring Security's string-pattern {@code requestMatchers(...)} resolves to {@code
         * MvcRequestMatcher} once it detects a servlet {@code WebApplicationContext} (needed
         * here for {@code MockMvcBuilders.webAppContextSetup}), and that requires this bean —
         * normally supplied by {@code @EnableWebMvc}, which this minimal context does not use.
         */
        @Bean
        org.springframework.web.servlet.handler.HandlerMappingIntrospector mvcHandlerMappingIntrospector() {
            return new org.springframework.web.servlet.handler.HandlerMappingIntrospector();
        }
    }
}
