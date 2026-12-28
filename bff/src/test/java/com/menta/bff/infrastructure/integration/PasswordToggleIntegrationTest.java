package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * «Mostrar contraseña» button of the login page (#935; WCAG 1.3.1, 2.1.1, 4.1.2, 4.1.3). The button is a
 * progressive enhancement: the server renders it {@code hidden} and a small same-origin script reveals it, so
 * the form works as before without JavaScript. The server never renders the password back.
 *
 * <p>What a real browser does with the script (reveal, toggle, re-hide on submit and on back) is not covered
 * here: there is no JavaScript engine in these tests.
 */
@DisplayName("Password toggle Integration Tests")
class PasswordToggleIntegrationTest extends BaseIntegrationTest {

    private static final Pattern TOGGLE = Pattern.compile("<button[^>]*\\bdata-password-toggle\\b[^>]*>[^<]*</button>");
    private static final Pattern PASSWORD_INPUT = Pattern.compile("<input[^>]*\\btype=\"password\"[^>]*>");
    /** The server renders {@code value=""} for an empty field; any content in it would be a leaked password. */
    private static final String FILLED_VALUE = "\\bvalue=\"[^\"]";
    private static final Pattern SCRIPT_SRC = Pattern.compile(
            "<script[^>]*\\bsrc=\"(/js/password-toggle-[0-9a-f]{32}\\.js)\"[^>]*\\bdefer\\b[^>]*>");

    @Test
    @DisplayName("/login renders one <button type=button> that controls the password input, hidden by default")
    void loginRendersAHiddenToggleButton() throws Exception {
        String main = mainOf(login("/login"));

        Matcher toggles = TOGGLE.matcher(main);
        assertThat(toggles.find()).as("a data-password-toggle button in the login form").isTrue();
        String button = toggles.group();
        assertThat(toggles.find()).as("only one toggle in the page").isFalse();

        assertThat(button)
                .startsWith("<button type=\"button\"")
                .containsPattern("\\bhidden\\b")
                .contains("aria-controls=\"password\"")
                .endsWith(">Mostrar contraseña</button>");
        assertThat(button).doesNotContain("aria-pressed").doesNotContain("disabled");
        // The copy of both states and the status messages come from the template, not from the script.
        assertThat(button)
                .contains("data-label-show=\"Mostrar contraseña\"")
                .contains("data-label-hide=\"Ocultar contraseña\"")
                .contains("data-status-shown=\"Contraseña visible\"")
                .contains("data-status-hidden=\"Contraseña oculta\"");
        // aria-controls points to an existing input of the form.
        assertThat(main).contains("id=\"password\"");
    }

    @Test
    @DisplayName("the toggle comes after the password field and a polite status region announces the state")
    void toggleFollowsTheFieldAndHasAStatusRegion() throws Exception {
        String main = mainOf(login("/login"));

        assertThat(main.indexOf("type=\"password\"")).isGreaterThan(0)
                .isLessThan(main.indexOf("data-password-toggle"));
        Matcher status = Pattern.compile("<span[^>]*\\bdata-password-toggle-status\\b[^>]*></span>").matcher(main);
        assertThat(status.find()).as("an empty status region, rendered once").isTrue();
        assertThat(status.group()).contains("role=\"status\"").contains("sr-only");
        assertThat(status.find()).isFalse();
    }

    @Test
    @DisplayName("the password input is untouched: still type=password, autocomplete=current-password, empty value")
    void passwordInputKeepsItsContract() throws Exception {
        Matcher input = PASSWORD_INPUT.matcher(mainOf(login("/login")));

        assertThat(input.find()).isTrue();
        assertThat(input.group())
                .contains("autocomplete=\"current-password\"")
                .contains("name=\"password\"")
                .contains("id=\"password\"")
                .doesNotContainPattern(FILLED_VALUE);
        assertThat(input.find()).as("a single password input").isFalse();
    }

    @ParameterizedTest(name = "{0}: the page never carries a password value and renders the button hidden again")
    @ValueSource(strings = {"/login", "/login?error", "/login?logout"})
    @DisplayName("re-rendering the login page (also after an error) renders no password and a hidden button")
    void reRenderedLoginNeverCarriesThePassword(String path) throws Exception {
        String main = mainOf(login(path));

        assertThat(PASSWORD_INPUT.matcher(main).results().map(MatchResult::group))
                .allSatisfy(input -> assertThat(input).doesNotContainPattern(FILLED_VALUE));
        assertThat(TOGGLE.matcher(main).results().map(MatchResult::group))
                .hasSize(1).allSatisfy(button -> assertThat(button).containsPattern("\\bhidden\\b"));
    }

    @Test
    @DisplayName("a failed login post does not echo the password into the redirect or the next page")
    void failedLoginDoesNotEchoThePassword() throws Exception {
        String typed = "Clave-Tipeada-935";
        WIRE_MOCK_SERVER.stubFor(
                WireMock.post(urlEqualTo("/api/v1/auth/login")).willReturn(aResponse().withStatus(401)));

        String location = mockMvc.perform(post("/login").param("email", "ana@example.com")
                        .param("password", typed).with(csrf()))
                .andReturn().getResponse().getHeader("Location");

        assertThat(location).isNotNull().doesNotContain(typed);
        assertThat(login("/login?error")).doesNotContain(typed);
    }

    @Test
    @DisplayName("the script is one content-hashed external file loaded deferred, with no inline script in the page")
    void scriptIsAnExternalHashedFile() throws Exception {
        String html = login("/login");

        assertThat(html).doesNotContainPattern("<script(?![^>]*\\bsrc=)");
        Matcher script = SCRIPT_SRC.matcher(mainOf(html));
        assertThat(script.find()).as("a deferred /js/password-toggle-<hash>.js script in the page").isTrue();
        String url = script.group(1);
        assertThat(script.find()).as("loaded once").isFalse();

        mockMvc.perform(get(url)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("the script only changes the inputs' type: re-hides on submit and pagehide/pageshow, sends nothing")
    void scriptHidesAgainAndNeverTransmitsTheValue() throws Exception {
        String body = mockMvc.perform(get("/js/password-toggle.js"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .contains("data-password-toggle", "'submit'", "'pageshow'", "'pagehide'", "aria-controls");
        // The value of the field is never read, stored or sent, and no inline-script escape hatch is used.
        assertThat(body)
                .doesNotContain(".value")
                .doesNotContain("localStorage")
                .doesNotContain("sessionStorage")
                .doesNotContain("document.cookie")
                .doesNotContain("fetch(")
                .doesNotContain("XMLHttpRequest")
                .doesNotContain("sendBeacon")
                .doesNotContain("eval(")
                .doesNotContain("innerHTML");
        assertThat(mockMvc.perform(get("/js/password-toggle.js")).andReturn().getResponse().getContentType())
                .contains("javascript");
    }

    private String login(String path) throws Exception {
        return mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
