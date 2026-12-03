package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The public list of virtual courses (#887) while the temporary membership landing (#685) is on: {@code /} serves
 * the landing even with a modality filter, so this page is the way to reach the virtual courses.
 */
@DisplayName("Virtual Courses with the membership landing on Integration Tests")
@TestPropertySource(properties = {
    "menta.landing.membership.enabled=true",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_01=https://pay.example.test/plan-1",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_02=https://pay.example.test/plan-2",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_03=https://pay.example.test/plan-3",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_04=https://pay.example.test/plan-4",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_05=https://pay.example.test/plan-5",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_06=https://pay.example.test/plan-6",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_07=https://pay.example.test/plan-7",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_08=https://pay.example.test/plan-8",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_09=https://pay.example.test/plan-9",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_10=https://pay.example.test/plan-10",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_11=https://pay.example.test/plan-11",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_12=https://pay.example.test/plan-12",
    "MENTA_LANDING_MEMBERSHIP_PAY_URL_13=https://pay.example.test/plan-13"
})
class VirtualCoursesLandingOnIntegrationTest extends BaseIntegrationTest {

    private static final String VIRTUAL_ID = "7c1d9e00-2222-4c3e-9a10-bbbbbbbbbbbb";

    private static final String LIST_BODY =
            """
            {"courses": [
              {"courseId": "%s", "modality": "VIRTUAL", "title": "Bachata Sensual (Lina)", "level": "BEGINNER",
               "physical": null, "virtual": {"premium": false}}
            ]}
            """.formatted(VIRTUAL_ID);

    private String page(String uri) throws Exception {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo("/api/v1/catalog/courses"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(LIST_BODY)));
        return mockMvc.perform(get(uri)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("/courses lists the virtual courses and links each one to its detail")
    void listsTheVirtualCourses() throws Exception {
        String main = mainOf(page("/courses"));

        assertThat(main).contains("Bachata Sensual (Lina)", "href=\"/courses/" + VIRTUAL_ID + "\"");
    }

    @Test
    @DisplayName("the menu (desktop and mobile) and the footer of a regular page link to the virtual classes")
    void menuAndFooterLinkToTheVirtualClasses() throws Exception {
        String html = page("/courses");

        assertThat(SiteChrome.occurrences(SiteChrome.header(html), "href=\"/courses\"")).isEqualTo(2);
        assertThat(SiteChrome.header(html)).contains("Clases virtuales");
        assertThat(SiteChrome.occurrences(SiteChrome.footer(html), "href=\"/courses\"")).isEqualTo(1);
        assertThat(SiteChrome.footer(html)).contains("Clases virtuales");
    }

    @Test
    @DisplayName("another public page also carries the link while the landing is on")
    void otherPagesCarryTheLink() throws Exception {
        String html = mockMvc.perform(get("/login")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(SiteChrome.header(html)).contains("href=\"/courses\"");
        assertThat(SiteChrome.footer(html)).contains("href=\"/courses\"");
    }

    @Test
    @DisplayName("/ keeps serving the landing, with or without the modality filter")
    void homeStillServesTheLanding() throws Exception {
        assertThat(page("/?modality=virtual")).contains("Full Pass");
    }
}
