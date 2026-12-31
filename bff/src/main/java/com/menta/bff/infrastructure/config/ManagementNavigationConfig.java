package com.menta.bff.infrastructure.config;

import com.menta.bff.application.management.ManagementNavigation;
import com.menta.bff.application.management.ManagementSection;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Catalog of the management area's sections (#354).
 *
 * <p>The bean is named {@code managementNavigation} because the shared management layout reads it from
 * the template ({@code @managementNavigation}). The roles of each section mirror the prefix rules in
 * {@link BffSecurityConfig}.
 * </p>
 */
@Configuration
public class ManagementNavigationConfig {

    /**
     * Every planned section is declared, but only the ones with a screen are enabled: an enabled entry
     * without one would be a dead link. Each screen issue (#367, #368, #370, #372, #373, ...) turns its own
     * section on ({@code enabled = true}) in the same change that adds its controller. Users (#378) was the
     * first one, then Recepción (#373), Cursos presenciales (#368), Pagos and Compras con excepción (#370),
     * Cursos virtuales (#367), Videos (#842) and Dispositivos (#372). The {@code sessions} entry stays
     * disabled: it is for the sessions screens that come after the courses ones.
     */
    @Bean
    public ManagementNavigation managementNavigation() {
        return new ManagementNavigation(List.of(
                new ManagementSection("content", "Contenido", "/gestion/contenido",
                        Set.of("ADMIN", "INSTRUCTOR"), false),
                new ManagementSection("sessions", "Sesiones", "/gestion/sesiones",
                        Set.of("ADMIN", "INSTRUCTOR"), false),
                new ManagementSection("cursos-presenciales", "Cursos presenciales", "/gestion/cursos-presenciales",
                        Set.of("ADMIN", "INSTRUCTOR"), true),
                new ManagementSection("cursos-virtuales", "Cursos virtuales", "/gestion/cursos-virtuales",
                        Set.of("ADMIN", "INSTRUCTOR"), true),
                new ManagementSection("videos", "Videos", "/gestion/videos",
                        Set.of("ADMIN", "INSTRUCTOR"), true),
                new ManagementSection("reception", "Recepción", "/gestion/recepcion",
                        Set.of("RECEPTIONIST", "ADMIN"), true),
                new ManagementSection("payments", "Pagos", "/gestion/pagos",
                        Set.of("ADMIN"), true),
                new ManagementSection("exception-purchases", "Compras con excepción",
                        "/gestion/compras-con-excepcion", Set.of("ADMIN"), true),
                new ManagementSection("devices", "Dispositivos", "/gestion/dispositivos",
                        Set.of("ADMIN"), true),
                new ManagementSection("users", "Usuarios", "/gestion/usuarios",
                        Set.of("ADMIN"), true)));
    }
}
