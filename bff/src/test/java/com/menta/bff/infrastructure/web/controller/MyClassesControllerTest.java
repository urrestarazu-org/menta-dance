package com.menta.bff.infrastructure.web.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.menta.bff.application.usecase.AttendanceHistoryView;
import com.menta.bff.application.usecase.GetAttendanceHistoryUseCase;
import com.menta.bff.application.usecase.GetUpcomingClassesUseCase;
import com.menta.bff.application.usecase.UpcomingClassesView;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

/** Unit tests of {@link MyClassesController} (#366): who may open the page is decided by the security chain. */
class MyClassesControllerTest {

    private static final String TOKEN = "access-token-abc";

    private final GetUpcomingClassesUseCase upcomingClasses = mock(GetUpcomingClassesUseCase.class);
    private final GetAttendanceHistoryUseCase attendanceHistory = mock(GetAttendanceHistoryUseCase.class);

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new MyClassesController(upcomingClasses, attendanceHistory))
            .setViewResolvers(new InternalResourceViewResolver("/templates/", ".html"))
            .build();

    private static AttendanceHistoryView attendance(boolean unavailable) {
        return new AttendanceHistoryView("2026-10", "octubre de 2026", Map.of("2026-10", "Octubre de 2026"),
                List.of(), null, unavailable);
    }

    @Test
    @DisplayName("both sections are read with the request's access token, the chosen month goes through and "
            + "the page is never cached")
    void bothSectionsWithTheToken() throws Exception {
        UpcomingClassesView upcoming = new UpcomingClassesView(List.of(), false);
        AttendanceHistoryView history = attendance(false);
        when(upcomingClasses.execute(TOKEN)).thenReturn(upcoming);
        when(attendanceHistory.execute(TOKEN, "2026-10")).thenReturn(history);

        mockMvc.perform(get("/mis-clases").param("mes", "2026-10")
                        .requestAttr(TokenRefreshFilter.ACCESS_TOKEN_ATTRIBUTE, TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("my-classes"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(model().attribute("upcomingClasses", upcoming))
                .andExpect(model().attribute("attendanceHistory", history));
        verify(upcomingClasses).execute(TOKEN);
        verify(attendanceHistory).execute(TOKEN, "2026-10");
    }

    @Test
    @DisplayName("without a month nor a token the page still renders: each use case decides on its own")
    void withoutMonthNorToken() throws Exception {
        UpcomingClassesView upcoming = new UpcomingClassesView(List.of(), true);
        AttendanceHistoryView history = attendance(true);
        when(upcomingClasses.execute(null)).thenReturn(upcoming);
        when(attendanceHistory.execute(null, null)).thenReturn(history);

        mockMvc.perform(get("/mis-clases"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("upcomingClasses", upcoming))
                .andExpect(model().attribute("attendanceHistory", history));
    }
}
