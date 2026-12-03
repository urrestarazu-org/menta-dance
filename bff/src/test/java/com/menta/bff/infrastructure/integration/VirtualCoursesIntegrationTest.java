package com.menta.bff.infrastructure.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.menta.bff.infrastructure.integration.HtmlSections.mainOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Full-stack rendering coverage for the public list of virtual courses (#887) against a WireMock-stubbed
 * catalog upstream, with the temporary membership landing off (the default).
 */
@DisplayName("Virtual Courses Integration Tests")
class VirtualCoursesIntegrationTest extends BaseIntegrationTest {

    private static final String LIST_URL = "/api/v1/catalog/courses";
    private static final String VIRTUAL_ID = "7c1d9e00-2222-4c3e-9a10-bbbbbbbbbbbb";
    private static final String PHYSICAL_ID = "0b6f3a52-1111-4c3e-9a10-aaaaaaaaaaaa";

    private static final String LIST_BODY =
            """
            {"courses": [
              {"courseId": "%s", "modality": "VIRTUAL", "title": "Bachata Sensual (Lina)", "level": "INTERMEDIATE",
               "physical": null, "virtual": {"premium": false}},
              {"courseId": "%s", "modality": "PHYSICAL", "title": "Salsa en vivo", "level": "ADVANCED",
               "physical": {"professorName": "María García", "dayOfWeek": "MONDAY", "startTime": "21:00",
                            "capacity": 12},
               "virtual": null}
            ]}
            """.formatted(VIRTUAL_ID, PHYSICAL_ID);

    private static final String DETAIL_BODY =
            """
            {"courseId": "%s", "title": "Bachata Sensual (Lina)", "description": "d",
             "level": "INTERMEDIATE", "isPremium": false, "modules": [],
             "stats": {"moduleCount": 0, "lessonCount": 0, "totalDuration": "0m"}}
            """.formatted(VIRTUAL_ID);

    private void stubCatalog(int status, String body) {
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(LIST_URL))
                .willReturn(aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body)));
    }

    private String page(String uri, int expectedStatus) throws Exception {
        return mockMvc.perform(get(uri))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("an anonymous visitor sees the published virtual courses and no physical class")
    void listsVirtualCoursesOnly() throws Exception {
        stubCatalog(200, LIST_BODY);

        String main = mainOf(page("/courses", 200));

        assertThat(main).contains("Clases virtuales", "Bachata Sensual (Lina)", "Intermedio");
        assertThat(main).doesNotContain("Salsa en vivo").doesNotContain("María García")
                .doesNotContain("Presencial");
    }

    @Test
    @DisplayName("each card links to the course detail page")
    void cardLinksToTheCourseDetail() throws Exception {
        stubCatalog(200, LIST_BODY);

        String main = mainOf(page("/courses", 200));

        assertThat(main).contains("href=\"/courses/" + VIRTUAL_ID + "\"")
                .doesNotContain("/classes/" + PHYSICAL_ID);
    }

    @Test
    @DisplayName("an anonymous visitor opens a listed course: the detail is public")
    void listedCourseDetailIsPublic() throws Exception {
        stubCatalog(200, LIST_BODY);
        WIRE_MOCK_SERVER.stubFor(WireMock.get(urlEqualTo(LIST_URL + "/" + VIRTUAL_ID))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(DETAIL_BODY)));

        String list = page("/courses", 200);
        assertThat(list).contains("href=\"/courses/" + VIRTUAL_ID + "\"");

        assertThat(page("/courses/" + VIRTUAL_ID, 200)).contains("Bachata Sensual (Lina)");
    }

    @Test
    @DisplayName("an empty virtual catalog shows a Spanish message instead of a list")
    void rendersEmptyMessage() throws Exception {
        stubCatalog(200, "{\"courses\": []}");

        String main = mainOf(page("/courses", 200));

        assertThat(main).contains("Todavía no hay clases virtuales disponibles.");
        assertThat(main).doesNotContainPattern("<li[\\s>]");
    }

    @Test
    @DisplayName("a catalog with only physical classes is the empty state, not a list of classes")
    void onlyPhysicalIsTheEmptyState() throws Exception {
        stubCatalog(200, LIST_BODY.replace("\"VIRTUAL\", \"title\": \"Bachata", "\"PHYSICAL\", \"title\": \"Bachata"));

        String main = mainOf(page("/courses", 200));

        assertThat(main).contains("Todavía no hay clases virtuales disponibles.");
        assertThat(main).doesNotContain("Salsa en vivo");
    }

    @Test
    @DisplayName("a catalog outage answers 503 with a Spanish notice and no upstream details")
    void degradesWithoutLeaking() throws Exception {
        stubCatalog(503, "{\"title\":\"Service unavailable\",\"detail\":\"db password\"}");

        String body = page("/courses", 503);

        assertThat(body).contains("No pudimos cargar las clases virtuales en este momento.");
        assertThat(body).doesNotContain("Service unavailable").doesNotContain("db password");
        assertThat(mainOf(body)).doesNotContain("Todavía no hay clases virtuales disponibles.");
    }

    @Test
    @DisplayName("an anonymous GET is not redirected to the login")
    void anonymousAccessIsNotRedirected() throws Exception {
        stubCatalog(200, LIST_BODY);

        mockMvc.perform(get("/courses")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("only GET /courses is public: any other verb needs a login")
    void onlyGetIsPublic() throws Exception {
        mockMvc.perform(post("/courses").with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("the menu (desktop and mobile) and the footer link to the virtual classes")
    void menuAndFooterLinkToTheVirtualClasses() throws Exception {
        stubCatalog(200, LIST_BODY);

        String html = page("/courses", 200);

        assertThat(SiteChrome.header(html)).contains("Clases virtuales");
        assertThat(SiteChrome.occurrences(SiteChrome.header(html), "href=\"/courses\"")).isEqualTo(2);
        assertThat(SiteChrome.footer(html)).contains("Clases virtuales");
        assertThat(SiteChrome.occurrences(SiteChrome.footer(html), "href=\"/courses\"")).isEqualTo(1);
    }

    @Test
    @DisplayName("the physical classes link stays next to the virtual one")
    void physicalLinkIsKept() throws Exception {
        stubCatalog(200, LIST_BODY);

        String html = page("/courses", 200);

        assertThat(SiteChrome.header(html)).contains("Clases presenciales").contains("Planes");
        assertThat(SiteChrome.footer(html)).contains("Clases presenciales").contains("Planes");
    }
}
