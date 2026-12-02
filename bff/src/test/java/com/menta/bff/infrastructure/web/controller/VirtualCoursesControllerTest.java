package com.menta.bff.infrastructure.web.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.menta.bff.application.usecase.CatalogView;
import com.menta.bff.application.usecase.GetCatalogViewUseCase;
import com.menta.bff.domain.model.CourseModality;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.View;

/** Standalone MockMvc tests for {@link VirtualCoursesController}; rendering is covered by the integration tier. */
@ExtendWith(MockitoExtension.class)
@DisplayName("VirtualCoursesController")
class VirtualCoursesControllerTest {

    @Mock
    private GetCatalogViewUseCase getCatalogViewUseCase;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        View noOpView = (model, request, response) -> {};
        mockMvc = MockMvcBuilders
                .standaloneSetup(new VirtualCoursesController(getCatalogViewUseCase))
                .setSingleView(noOpView)
                .build();
    }

    @Test
    @DisplayName("renders the virtual-courses view with the catalog filtered by the virtual modality")
    void rendersTheVirtualCatalog() throws Exception {
        CatalogView catalog = new CatalogView(List.of(), CourseModality.VIRTUAL, false);
        when(getCatalogViewUseCase.execute("virtual")).thenReturn(catalog);

        mockMvc.perform(get("/courses"))
                .andExpect(status().isOk())
                .andExpect(view().name("virtual-courses"))
                .andExpect(model().attribute("catalog", catalog));
        verify(getCatalogViewUseCase).execute("virtual");
    }

    @Test
    @DisplayName("ignores a modality query parameter: the page is always the virtual list")
    void ignoresTheModalityParameter() throws Exception {
        CatalogView catalog = new CatalogView(List.of(), CourseModality.VIRTUAL, false);
        when(getCatalogViewUseCase.execute("virtual")).thenReturn(catalog);

        mockMvc.perform(get("/courses").param("modality", "physical")).andExpect(status().isOk());

        verify(getCatalogViewUseCase).execute("virtual");
    }

    @Test
    @DisplayName("answers 503 with the degraded list when the catalog is down")
    void answers503WhenUnavailable() throws Exception {
        when(getCatalogViewUseCase.execute("virtual"))
                .thenReturn(new CatalogView(List.of(), CourseModality.VIRTUAL, true));

        mockMvc.perform(get("/courses"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(view().name("virtual-courses"));
    }
}
