package com.menta.auth.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.menta.auth.domain.model.Role;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security configuration for :api:auth.
 *
 * <p>Wires the JWT bearer filter before UsernamePasswordAuthenticationFilter so
 * authenticated requests populate the SecurityContext, installs the
 * RoleAuthorizationManager as the path-prefix authorization manager, and
 * exposes default rules so public + authenticated routes have a stable
 * default-deny fail policy.
 *
 * <p>Path policy:
 *   - PUT/GET /api/v1/virtual/lessons/{lessonId}/progress and
 *     POST /api/v1/virtual/lessons/{lessonId}/complete → authenticated
 *     (any role) (#52, US-VIRTUAL-005; these share the
 *     /api/v1/virtual/lessons/** prefix with the public lesson-detail
 *     permitAll rule below, which has no HttpMethod restriction and would
 *     otherwise cover them too — declared first so first-match-wins picks
 *     these method-scoped entries instead).
 *   - GET /api/v1/virtual/courses/{courseId}/progress → authenticated
 *     (any role) (#52, US-VIRTUAL-005; unmapped otherwise, which would fall
 *     through to anyRequest()'s permissive default grant — same
 *     explicit-matcher reasoning as #130's DELETE rule below).
 *   - GET /api/v1/virtual/courses/me/in-progress → authenticated (any role)
 *     (#765; the caller's own in-progress courses, the user id comes from
 *     the JWT principal. Not covered by the course-progress rule above and
 *     unmapped otherwise, same explicit-matcher reasoning).
 *   - /api/v1/auth/login and /api/v1/auth/refresh → permitAll (controllers handle credentials).
 *   - /api/v1/auth/logout → authenticated Bearer access token required.
 *   - /api/v1/auth/forgot-password and /api/v1/auth/reset-password → permitAll
 *     (US-AUTH-005/006; the reset token itself is the temporary authorization).
 *   - /api/v1/billing/plans and /api/v1/billing/plans/** → permitAll
 *     (US-BILLING-001; public plan catalog, no account required to browse).
 *   - GET /api/v1/billing/physical/courses/{courseId}/pricing → permitAll
 *     (US-BILLING-009; reading a course's current price requires no
 *     account). PUT on the same path is a separate rule below, restricted to
 *     ADMIN/INSTRUCTOR — ownership of the specific course is checked in the
 *     use case, not here.
 *   - POST /api/v1/billing/physical/quotes → authenticated (any role)
 *     (US-BILLING-006; a quote is not persisted for an anonymous caller. No
 *     specific role is required and no coarse role gate applies here — this
 *     matcher only proves the caller holds a valid Bearer token, since an
 *     unmapped path otherwise falls through to a grant via {@code
 *     RoleAuthorizationManager}).
 *   - POST /api/v1/billing/subscriptions → authenticated (any role)
 *     (US-BILLING-010, #116; the subscription and its payment are bound to
 *     the token's user — the client never says whose they are. Same
 *     explicit-matcher reasoning as the quotes rule above.)
 *   - POST /api/v1/billing/physical/purchases → authenticated (any role)
 *     (#41, US-PHYSICAL-004; the purchase's Payment is bound to the token's
 *     user, never a body field. Unmapped otherwise, which would fall through
 *     to anyRequest()'s permissive default grant — same explicit-matcher
 *     reasoning as #32's GET /subscriptions/me rule below, verified with a
 *     real security-filter-chain test in SecurityConfigTest.)
 *   - DELETE /api/v1/billing/subscriptions/me → authenticated (any role)
 *     (US-BILLING-011, #130; self-service cancellation of the caller's own
 *     subscription. The POST rule above is method-scoped and does not cover
 *     DELETE, so without this explicit matcher the path would fall through
 *     to anyRequest()'s permissive default grant — see this same rule's own
 *     comment below.)
 *   - GET /api/v1/billing/subscriptions/me and
 *     GET /api/v1/billing/subscriptions/me/history → authenticated (any role)
 *     (US-BILLING-004, #32; a user reading their own subscription status and
 *     history. Unlike the DELETE /me rule above, these two GET paths need an
 *     explicit matcher: {@code anyRequest()} below defers to {@code
 *     RoleAuthorizationManager}, whose own fall-through semantics grant an
 *     unmapped path regardless of authentication — confirmed end-to-end by
 *     {@code SubscriptionStatusIntegrationTest}'s unauthenticated-request
 *     scenarios, which is why this matcher exists rather than only javadoc.)
 *   - DELETE /api/v1/admin/billing/subscriptions/{subscriptionId} → ADMIN
 *     (US-BILLING-011, #130; already covered by the generic
 *     /api/v1/admin/** rule below — no separate matcher needed.)
 *   - GET /api/v1/admin/billing/subscriptions?userId= → ADMIN
 *     (#371; an admin lists another user's subscriptions. Same as the rule
 *     above: the generic /api/v1/admin/** rule below covers it, pinned by
 *     SecurityConfigTest.)
 *   - POST /api/v1/admin/billing/plans → ADMIN
 *     (#762; an admin creates a billing plan. Same as the rule above: the
 *     generic /api/v1/admin/** rule below covers it, pinned by
 *     SecurityConfigTest.)
 *   - /api/v1/catalog/courses and /api/v1/catalog/courses/** → permitAll
 *     (#95; public course catalog composed from Physical/Virtual, no
 *     account required to browse).
 *   - GET /api/v1/virtual/lessons and /api/v1/virtual/lessons/** → permitAll
 *     (#48, US-VIRTUAL-003; public lesson-detail read. Free lessons
 *     resolve without an account; callers with no entitlement on a
 *     premium lesson hit the public advice chain — anonymous → 403
 *     ProblemDetail, identified-but-not-subscribed → 200 with
 *     {@code access.allowed=false}).
 *   - /api/v1/billing/payments/mercadopago/webhook → permitAll
 *     (US-BILLING-002; Mercado Pago has no Bearer token — the controller's
 *     own HMAC signature verification is the authorization mechanism).
 *   - POST /api/v1/billing/payments/{paymentId}/proof → authenticated
 *     (any role) (#31, US-BILLING-003, design C8; the payment's owner
 *     submits their own bank-transfer proof, resolved from the token, never
 *     a body field. Otherwise unmapped, so it would fall through to
 *     anyRequest()'s permissive default grant. This matcher's path shape —
 *     a wildcard segment followed by a fixed /proof suffix — can never
 *     match the webhook path above, which has no /proof suffix, so the two
 *     rules never shadow each other regardless of declaration order).
 *   - GET /api/v1/billing/payments/{paymentId} → authenticated (any role)
 *     (#31, US-BILLING-003, design C9; the payment's owner reads their own
 *     status, resolved from the token. A single-segment wildcard can never
 *     match the two-segment webhook path above, so both rules stay mutually
 *     exclusive regardless of declaration order). The same wildcard also gates
 *     GET /api/v1/billing/payments/me (#767), the student's own payments.
 *   - GET /api/v1/physical/attendance/me        → authenticated (any role)
 *     (#39, US-PHYSICAL-002 P1; the acting student reads their OWN month —
 *     the student id comes from the JWT principal, this endpoint has no
 *     studentId parameter to abuse).
 *   - GET /api/v1/physical/sessions/me          → STUDENT only
 *     (#356; the acting student lists the upcoming sessions they hold a confirmed
 *     assignment for — the student id comes from the JWT principal, there is no
 *     studentId parameter. Unlike attendance/me above, any other role is a 403.
 *     The single-segment wildcard in the access-qr/check-ins rules below cannot
 *     match this two-segment path, so the rules stay mutually exclusive).
 *   - GET /api/v1/admin/physical/attendance/{studentId} → ADMIN or INSTRUCTOR
 *     (#39, US-PHYSICAL-002 P2; elevated read of ANOTHER student's month.
 *     Must be declared before the generic /api/v1/admin/** rule below — that
 *     rule is a prefix match that WOULD otherwise catch this path and
 *     incorrectly 403 an INSTRUCTOR, who is a legitimate caller here.
 *     INSTRUCTOR is narrowed to their own courses inside the query, design
 *     C1, never by this matcher).
 *   - /actuator/health                          → permitAll
 *   - /api/v1/users/register                    → permitAll (public registration; PR2 contract)
 *   - GET /api/v1/users/me                      → authenticated (any role)
 *     (#749; the caller reads their OWN account — the user id comes from the
 *     JWT principal, this endpoint has no userId parameter to abuse. Otherwise
 *     unmapped, so it would fall through to anyRequest()'s permissive default
 *     grant).
 *   - /api/v1/admin/physical/courses/**         → ADMIN or INSTRUCTOR
 *     (#42; a PROFESOR manages their own courses under the admin prefix —
 *     evaluated before the generic /api/v1/admin/** rule below, since
 *     Spring evaluates authorizeHttpRequests matchers in declaration order
 *     and the first match wins. Resource-level ownership — an INSTRUCTOR
 *     touching a course they don't own — is checked in the use case, not
 *     here; this rule only proves the caller is one of the two roles that
 *     may reach the controller at all).
 *   - GET /api/v1/admin/physical/sessions       → ADMIN, INSTRUCTOR or RECEPTIONIST
 *     (#355; the staff listing of a day's sessions across every course. Exact method and
 *     path only: it opens nothing else under /admin/physical/sessions/**, and must be
 *     declared before that rule below since first match wins).
 *   - GET /api/v1/admin/physical/sessions/{sessionId}/roster → ADMIN, INSTRUCTOR or RECEPTIONIST
 *     (#355; who holds a confirmed spot in a session and who already checked in, so the front
 *     desk knows whom to check in. Exact method and single-segment pattern: nothing else under
 *     /admin/physical/sessions/** opens, and it must come before that rule below).
 *   - /api/v1/admin/physical/sessions/**        → ADMIN or INSTRUCTOR
 *     (#43; updating a session lives under a DIFFERENT top-level prefix
 *     than /admin/physical/courses/** above — that matcher does not cover
 *     it — so it needs its own rule, same reasoning and ordering).
 *   - POST /api/v1/physical/sessions/{sessionId}/access-qr → authenticated
 *     (any role) (US-PHYSICAL-001 escenario 1; a confirmed student requests
 *     their own ephemeral check-in QR — same explicit-matcher reasoning as
 *     #37's quotes rule, no specific role required).
 *   - POST /api/v1/physical/sessions/{sessionId}/check-ins → permitAll
 *     (US-PHYSICAL-001 escenario 2; the door reader has no user session — it
 *     authenticates with a shared device token the use case itself verifies,
 *     never the filter chain).
 *   - /api/v1/admin/virtual/courses/**          → ADMIN or INSTRUCTOR
 *   - /api/v1/admin/virtual/modules/**          → ADMIN or INSTRUCTOR
 *   - /api/v1/admin/virtual/lessons/**          → ADMIN or INSTRUCTOR
 *     (#54; course/module/lesson management each live under their own
 *     top-level prefix — same three-way split as Physical's courses vs.
 *     sessions, same first-match-wins ordering rationale. Ownership of the
 *     specific course a module/lesson belongs to is checked in the use
 *     case, never here.)
 *   - GET /api/v1/admin/virtual/videos          → ADMIN or INSTRUCTOR
 *   - PUT /api/v1/admin/virtual/videos/{videoId} → ADMIN or INSTRUCTOR
 *     (#840 / #841, ADR-0049: the listing and the rename. Which videos an INSTRUCTOR sees or may rename is decided
 *     in the use case.)
 *   - GET /api/v1/admin/virtual/videos/{videoId}/stream → ADMIN or INSTRUCTOR (#864: the signed preview URL of any
 *     video of the library; no ownership check, since an instructor sees the whole library since #861.)
 *   - DELETE /api/v1/admin/virtual/videos/{videoId} → ADMIN only (#841, decision of #832: an instructor never
 *     deletes a video; the rest of the prefix stays ADMIN-only via /api/v1/admin/**.)
 *   - PUT /api/v1/billing/physical/courses/{courseId}/pricing → ADMIN or
 *     INSTRUCTOR (US-BILLING-009, #37; the GET permitAll rule above covers
 *     the same path for reads — Spring Security matches per-HTTP-method, so
 *     both rules apply to the same prefix without conflict. Ownership of
 *     the specific course is checked in the use case, never here.)
 *   - everything else under /api/v1/admin/**    → requires ADMIN authority
 *   - everything else under /api/v1/instructor/** → requires INSTRUCTOR authority
 *   - other authenticated paths                 → fall-through via RoleAuthorizationManager.
 *
 * <p>The @EnableScheduling annotation lights up @Scheduled tasks so the
 * OutboxBlacklistReconciler (wired in :api:app) can drive its pull-batch
 * cadence without an external scheduler.
 */
@Configuration
@EnableWebSecurity
@EnableScheduling
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        JwtAuthenticationFilter jwtAuthenticationFilter,
        RoleAuthorizationManager roleAuthorizationManager,
        ObjectMapper objectMapper
    ) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // #52, US-VIRTUAL-005: lesson progress and completion are per-caller
                // student data, but /api/v1/virtual/lessons/** below is permitAll with
                // no HttpMethod restriction, so it covers every verb on this same
                // prefix. Declared first — first-match-wins — so these method-scoped
                // entries win over that wildcard instead of falling through to it.
                .requestMatchers(
                    HttpMethod.PUT, "/api/v1/virtual/lessons/*/progress"
                ).authenticated()
                .requestMatchers(
                    HttpMethod.GET, "/api/v1/virtual/lessons/*/progress"
                ).authenticated()
                .requestMatchers(
                    HttpMethod.POST, "/api/v1/virtual/lessons/*/complete"
                ).authenticated()
                // #52, US-VIRTUAL-005: the course-progress aggregate has no other
                // matcher at all, so without this explicit entry it would fall through
                // to anyRequest().access(roleAuthorizationManager) below, whose own
                // fall-through semantics grant unmapped paths regardless of
                // authentication (see that rule's comment further down).
                .requestMatchers(
                    HttpMethod.GET, "/api/v1/virtual/courses/*/progress"
                ).authenticated()
                // #765: the caller's own in-progress courses (the user id comes from the
                // token). The rule above never matches this path (its last segment is
                // in-progress, not progress), so without this entry it would also fall
                // through to anyRequest()'s permissive default grant.
                .requestMatchers(
                    HttpMethod.GET, "/api/v1/virtual/courses/me/in-progress"
                ).authenticated()
                // Login and refresh authenticate their own credentials. Logout requires
                // a valid access Bearer token, while its refresh is supplied separately.
                .requestMatchers(
                    "/api/v1/auth/login",
                    "/api/v1/auth/refresh",
                    "/api/v1/auth/register",
                    "/api/v1/auth/activate/**",
                    "/api/v1/auth/resend-activation",
                    "/api/v1/auth/forgot-password",
                    "/api/v1/auth/reset-password",
                    "/api/v1/billing/plans",
                    "/api/v1/billing/plans/**",
                    "/api/v1/billing/payments/mercadopago/webhook",
                    "/api/v1/catalog/courses",
                    "/api/v1/catalog/courses/**",
                    "/api/v1/virtual/lessons",
                    "/api/v1/virtual/lessons/**"
                ).permitAll()
                // US-BILLING-009, #37: reading a course's current price requires no account.
                // The PUT rule below covers the same path for writes.
                .requestMatchers(
                    HttpMethod.GET, "/api/v1/billing/physical/courses/*/pricing"
                ).permitAll()
                .requestMatchers("/api/v1/auth/logout").authenticated()
                // US-BILLING-006: any authenticated user may request a quote — no role
                // restriction, and this path is otherwise unmapped so it would fall
                // through to a grant without this explicit rule.
                .requestMatchers(HttpMethod.POST, "/api/v1/billing/physical/quotes").authenticated()
                // US-BILLING-010, #116: any authenticated user may open a subscription
                // checkout. Declared before the generic /api/v1/admin/** gate below and
                // before anyRequest(), same first-match-wins ordering as #37 and #34.
                // The owning user comes from the token, never from the body.
                .requestMatchers(HttpMethod.POST, "/api/v1/billing/subscriptions").authenticated()
                // #41, US-PHYSICAL-004: any authenticated user may open a physical purchase
                // checkout. Otherwise unmapped, so it would fall through to anyRequest()'s
                // permissive default grant without this explicit matcher.
                .requestMatchers(HttpMethod.POST, "/api/v1/billing/physical/purchases").authenticated()
                // #31, US-BILLING-003 (design C8): the payment's owner submits a bank-transfer
                // proof against their own Payment, resolved from the token in PaymentController,
                // never a body field. Method-and-path scoped rather than a broad payments/**
                // matcher so it can never shadow /api/v1/billing/payments/mercadopago/webhook
                // (permitAll above): that path has no /proof suffix, so the two matchers can
                // never overlap regardless of declaration order — verified end-to-end by
                // SecurityConfigTest.
                .requestMatchers(HttpMethod.POST, "/api/v1/billing/payments/*/proof").authenticated()
                // #31, US-BILLING-003 (design C9): the payment's owner reads their own status,
                // resolved from the token in PaymentController, never a path or query parameter.
                // This wildcard-segment matcher can never match the webhook path above (it has an
                // extra /mercadopago/webhook suffix) nor the /proof matcher immediately above
                // (different HTTP method — Spring Security matches per method), so all three rules
                // stay mutually exclusive regardless of declaration order — verified end-to-end by
                // SecurityConfigTest. #767: it also gates GET .../payments/me (one segment), the
                // student's own payments — pinned by SecurityConfigTest too.
                .requestMatchers(HttpMethod.GET, "/api/v1/billing/payments/*").authenticated()
                // #33, US-BILLING-005 (design C5/C6): the signed-token proof viewer. permitAll is the
                // credential decision, not an absence of one — the HMAC token in ?token= IS the credential
                // and PaymentProofController rejects an absent/tampered/expired one with 403. The browser
                // follows a signed URL with no Authorization header, so an authenticated() rule would break
                // the flow, and this path is NOT under /api/v1/admin/**. Without this explicit matcher it
                // falls through to anyRequest()'s permissive grant — which is the same outcome by accident
                // instead of by decision, and untestable as intent. Non-overlap (design C6's table): the
                // POST proof rule above is a different HTTP method; the GET .../payments/* rule immediately
                // above matches only ONE path segment after payments, while this path has TWO
                // (.../{paymentId}/proof); the mercadopago/webhook permitAll rule has a different fixed
                // final segment (webhook, never proof); and /api/v1/admin/** is a different prefix
                // entirely. Declaration order is therefore immaterial for correctness — pinned by
                // SecurityConfigTest.
                .requestMatchers(HttpMethod.GET, "/api/v1/billing/payments/*/proof").permitAll()
                // US-BILLING-011, #130: self-service cancellation is DELETE, a different HTTP
                // method than the POST rule immediately above — Spring Security matches per
                // method, so it needs its own explicit entry or it falls through to a grant via
                // anyRequest() below (that method's own comment already documents why).
                .requestMatchers(HttpMethod.DELETE, "/api/v1/billing/subscriptions/me").authenticated()
                // US-BILLING-004, #32: reading one's own subscription status/history is GET, a
                // different HTTP method than the DELETE rule immediately above — same
                // first-match-wins reasoning, and required because anyRequest() below defers to
                // RoleAuthorizationManager, which grants unmapped paths regardless of
                // authentication (see that rule's own comment further down).
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/v1/billing/subscriptions/me",
                    "/api/v1/billing/subscriptions/me/history"
                ).authenticated()
                // US-PHYSICAL-001 escenario 2: the door reader has no user session — it
                // authenticates with a shared device token the use case itself verifies.
                .requestMatchers(HttpMethod.POST, "/api/v1/physical/sessions/*/check-ins").permitAll()
                // US-PHYSICAL-001 escenario 1: any authenticated student may request their
                // own ephemeral check-in QR — no specific role required.
                .requestMatchers(HttpMethod.POST, "/api/v1/physical/sessions/*/access-qr").authenticated()
                // #39, US-PHYSICAL-002: any authenticated student reads their OWN month. The
                // student id comes from the JWT principal; this endpoint has no studentId
                // parameter to abuse.
                .requestMatchers(HttpMethod.GET, "/api/v1/physical/attendance/me").authenticated()
                // #356: the student's own upcoming sessions. STUDENT only — unlike attendance/me
                // above, an ADMIN or INSTRUCTOR has no "own" assignments to list here. The
                // student id comes from the JWT principal; no studentId parameter exists.
                .requestMatchers(HttpMethod.GET, "/api/v1/physical/sessions/me").hasRole("STUDENT")
                // #39, US-PHYSICAL-002 P2: elevated read of ANOTHER student's month. Must be
                // declared before the generic /api/v1/admin/** rule below (hasRole("ADMIN")
                // only) — that rule WOULD match this path (it's a prefix match) and would
                // incorrectly 403 an INSTRUCTOR, who is a legitimate caller here. This is the
                // opposite failure mode from an unmapped path falling through to a permissive
                // grant, but the same root cause: first-match-wins means the more specific rule
                // must come first. INSTRUCTOR is admitted by this matcher and narrowed to their
                // own courses inside the query (design C1), never by the matcher itself.
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/physical/attendance/*")
                    .hasAnyRole("ADMIN", "INSTRUCTOR")
                .requestMatchers("/actuator/health").permitAll()
                .requestMatchers("/api/v1/users/register").permitAll()
                // #749: any authenticated user reads their OWN account. The user id comes from the
                // JWT principal; this endpoint has no userId parameter to abuse. Required because
                // anyRequest() below defers to RoleAuthorizationManager, which grants unmapped paths
                // regardless of authentication.
                .requestMatchers(HttpMethod.GET, "/api/v1/users/me").authenticated()
                // #42: ADMIN and INSTRUCTOR share this prefix; ownership of a specific
                // course is enforced in the use case, not here. Must be declared before
                // the generic /api/v1/admin/** rule below — first match wins.
                .requestMatchers("/api/v1/admin/physical/courses/**").hasAnyRole("ADMIN", "INSTRUCTOR")
                // #355: the staff day listing. EXACT method and path: reception may read the day's
                // sessions to find who to check in, but must not reach anything else under
                // /sessions/** (the PATCH below stays ADMIN or INSTRUCTOR). Declared before the
                // /sessions/** rule — first match wins.
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/physical/sessions")
                    .hasAnyRole("ADMIN", "INSTRUCTOR", "RECEPTIONIST")
                // #355: the roster of one session. Same reasoning, one wildcard segment for the
                // session id and the exact GET method, so reception still cannot PATCH or read the
                // session itself. Declared before the /sessions/** rule below.
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/physical/sessions/*/roster")
                    .hasAnyRole("ADMIN", "INSTRUCTOR", "RECEPTIONIST")
                // #43: different top-level prefix than /courses/** above — needs its own
                // matcher, same first-match-wins ordering rationale.
                .requestMatchers("/api/v1/admin/physical/sessions/**").hasAnyRole("ADMIN", "INSTRUCTOR")
                // #44, US-PHYSICAL-007: device-registry administration is ADMIN-only. Unlike the
                // /courses/** and /sessions/** matchers above, an INSTRUCTOR may NOT mint, rotate or
                // revoke a reader credential. Declared before the generic /api/v1/admin/** rule below —
                // first-match-wins means a matcher placed after it would be unreachable dead code.
                .requestMatchers("/api/v1/admin/physical/devices/**").hasRole("ADMIN")
                // #54: course/module/lesson management, each its own top-level prefix.
                .requestMatchers("/api/v1/admin/virtual/courses/**").hasAnyRole("ADMIN", "INSTRUCTOR")
                .requestMatchers("/api/v1/admin/virtual/modules/**").hasAnyRole("ADMIN", "INSTRUCTOR")
                .requestMatchers("/api/v1/admin/virtual/lessons/**").hasAnyRole("ADMIN", "INSTRUCTOR")
                // #840 / #841, ADR-0049: the video listing and the rename are opened to INSTRUCTOR, each by its exact
                // method and path; ownership of what an instructor sees or renames is resolved in the use case,
                // never here. The delete is declared ADMIN-only on purpose (decision of #832), so that it stays
                // so even if the generic rule below ever changes; any other method or path of the prefix falls
                // under that generic /api/v1/admin/** ADMIN rule.
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/virtual/videos").hasAnyRole("ADMIN", "INSTRUCTOR")
                .requestMatchers(HttpMethod.PUT, "/api/v1/admin/virtual/videos/*").hasAnyRole("ADMIN", "INSTRUCTOR")
                // #864: the preview URL of any video of the library (GET only), for both roles; nothing of the
                // lessons or their owners takes part, so there is no ownership check behind it.
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/virtual/videos/*/stream")
                    .hasAnyRole("ADMIN", "INSTRUCTOR")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/admin/virtual/videos/*").hasRole("ADMIN")
                // US-BILLING-009, #37: PUT restricted to ADMIN/INSTRUCTOR; the GET rule
                // above already covers this same path for reads (per-HTTP-method matching).
                .requestMatchers(
                    HttpMethod.PUT, "/api/v1/billing/physical/courses/*/pricing"
                ).hasAnyRole("ADMIN", "INSTRUCTOR")
                // Coarse-grained role gates.
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/instructor/**").hasRole("INSTRUCTOR")
                // Anything else: defer to RoleAuthorizationManager (longest path-prefix wins,
                // unmapped paths fall through to a grant so controller-layer checks apply).
                .anyRequest().access(roleAuthorizationManager)
            )
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(ProblemJsonSecurityHandlers.authenticationEntryPoint(objectMapper))
                .accessDeniedHandler(ProblemJsonSecurityHandlers.accessDeniedHandler(objectMapper))
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public RoleAuthorizationManager roleAuthorizationManager() {
        Map<String, Set<Role>> pathToRoles = new LinkedHashMap<>();
        pathToRoles.put("/api/v1/admin/**", Set.of(Role.ADMIN));
        pathToRoles.put("/api/v1/instructor/**", Set.of(Role.INSTRUCTOR));
        return new RoleAuthorizationManager(pathToRoles);
    }

    /**
     * UserDetailsService bridge — kept as the in-memory stub so Spring
     * Security's UserDetailsService contract has a bean. Real authentication
     * flows run via JwtAuthenticationFilter + TokenUserDetailsService (a
     * regular @Service bean).
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager();
    }
}
