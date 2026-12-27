package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

/**
 * Where the membership landing lives (#950): {@code /} is always the catalog home, {@code /membresia} is the
 * landing, public and with no switch, and the site footer links to it with or without a session. A
 * {@code MENTA_LANDING_MEMBERSHIP_ENABLED} left over in an environment is ignored. Uses the real use case and the
 * real tiers of application.yml.
 */
@DisplayName("Membership routing Integration Tests")
@TestPropertySource(properties = {
    "MENTA_LANDING_MEMBERSHIP_ENABLED=false",
    "menta.landing.membership.enabled=false"
})
class MembershipRoutingIntegrationTest extends BaseIntegrationTest {

    private static final String FOOTER_LINK = "href=\"/membresia\"";

    @BeforeEach
    void stubCatalog() {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/catalog/courses")).willReturn(aResponse()
                .withStatus(200).withHeader("Content-Type", "application/json").withBody("{\"courses\": []}")));
    }

    private String body(String uri) throws Exception {
        return mockMvc.perform(get(uri)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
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

    @ParameterizedTest(name = "GET {0} is the catalog home, never the landing")
    @ValueSource(strings = {"/", "/?modality=virtual", "/?modality=physical"})
    @DisplayName("/ always serves the catalog home, with or without a modality filter")
    void homeIsAlwaysTheCatalog(String uri) throws Exception {
        String html = body(uri);

        assertThat(html).contains("Aprendé a tu ritmo")
                .doesNotContain("Full Pass")
                .doesNotContain("data-price-row");
        WIRE_MOCK_SERVER.verify(WireMock.getRequestedFor(urlEqualTo("/api/v1/catalog/courses")));
    }

    @Test
    @DisplayName("/membresia is public: an anonymous visitor gets the landing, not a redirect to the login")
    void membershipIsPublic() throws Exception {
        String html = body("/membresia");

        assertThat(html).contains("Membresía Full Pass Menta 2027").contains("data-price-row")
                .doesNotContain("Aprendé a tu ritmo");
        WIRE_MOCK_SERVER.verify(0, WireMock.getRequestedFor(urlEqualTo("/api/v1/catalog/courses")));
    }

    @Test
    @DisplayName("/membresia only answers GET: other verbs do not open it")
    void membershipIsGetOnly() throws Exception {
        int postStatus = mockMvc.perform(post("/membresia").with(csrf())).andReturn().getResponse().getStatus();

        assertThat(postStatus).isNotEqualTo(200);
    }

    @Test
    @DisplayName("the landing keeps its own brand chrome: the logo leads to the home and the footer has no site links")
    void landingKeepsItsChrome() throws Exception {
        String html = body("/membresia");

        assertThat(SiteChrome.header(html)).contains("href=\"/\"");
        assertThat(SiteChrome.footer(html)).doesNotContain(FOOTER_LINK);
    }

    @ParameterizedTest(name = "{0} shows Membresía in the footer")
    @ValueSource(strings = {"/", "/contacto", "/login", "/registro", "/courses"})
    @DisplayName("an anonymous visitor sees the footer link to /membresia on every page with the site footer")
    void anonymousSeesTheFooterLink(String path) throws Exception {
        String footer = SiteChrome.footer(body(path));

        assertThat(SiteChrome.occurrences(footer, FOOTER_LINK)).isEqualTo(1);
        assertThat(footer).containsPattern("href=\"/membresia\"[^>]*>\\s*Membresía\\s*</a>");
    }

    @ParameterizedTest(name = "{0} sees Membresía in the footer when signed in")
    @ValueSource(strings = {"STUDENT", "ADMIN"})
    @DisplayName("a signed-in user also sees the footer link to /membresia")
    void signedInSeesTheFooterLink(String role) throws Exception {
        Cookie session = logIn(role);

        for (String path : new String[] {"/", "/contacto", "/dashboard"}) {
            String html = mockMvc.perform(get(path).cookie(session)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(SiteChrome.occurrences(SiteChrome.footer(html), FOOTER_LINK))
                    .as("%s footer", path).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("the link is not added to the top navigation")
    void headerHasNoMembershipLink() throws Exception {
        assertThat(SiteChrome.header(body("/"))).doesNotContain(FOOTER_LINK);
    }
}
