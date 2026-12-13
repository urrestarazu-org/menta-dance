package com.menta.auth.infrastructure.link;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ConfiguredAccountTokenLinkBuilderTest {

    @Test
    void builds_the_links_like_the_emails_do() {
        ConfiguredAccountTokenLinkBuilder builder = new ConfiguredAccountTokenLinkBuilder(
            "https://menta.example/", "restablecer-contrasena", "https://menta.example", "/activar/");

        assertThat(builder.passwordResetLink("abc_DEF-123"))
            .isEqualTo("https://menta.example/restablecer-contrasena/abc_DEF-123");
        assertThat(builder.activationLink("xyz")).isEqualTo("https://menta.example/activar/xyz");
    }

    @Test
    void uses_the_default_paths_of_the_mail_adapters() {
        ConfiguredAccountTokenLinkBuilder builder = new ConfiguredAccountTokenLinkBuilder(
            "http://localhost:8080", "/restablecer-contrasena/", "http://localhost:8080", "/activar/");

        assertThat(builder.passwordResetLink("t")).isEqualTo("http://localhost:8080/restablecer-contrasena/t");
        assertThat(builder.activationLink("t")).isEqualTo("http://localhost:8080/activar/t");
    }

    @Test
    void refuses_blank_configuration_and_blank_tokens_without_echoing_them() {
        assertThatThrownBy(() -> new ConfiguredAccountTokenLinkBuilder(" ", "/r/", "http://a", "/a/"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("password reset public base URL cannot be blank");
        assertThatThrownBy(() -> new ConfiguredAccountTokenLinkBuilder("http://a", null, "http://a", "/a/"))
            .hasMessage("password reset link path cannot be blank");
        assertThatThrownBy(() -> new ConfiguredAccountTokenLinkBuilder("http://a", "/r/", "", "/a/"))
            .hasMessage("activation public base URL cannot be blank");
        assertThatThrownBy(() -> new ConfiguredAccountTokenLinkBuilder("http://a", "/r/", "http://a", " "))
            .hasMessage("activation link path cannot be blank");

        ConfiguredAccountTokenLinkBuilder builder =
            new ConfiguredAccountTokenLinkBuilder("http://a", "/r/", "http://a", "/a/");
        assertThatThrownBy(() -> builder.passwordResetLink(" ")).hasMessage("raw token cannot be blank");
        assertThatThrownBy(() -> builder.activationLink(null)).hasMessage("raw token cannot be blank");
    }
}
