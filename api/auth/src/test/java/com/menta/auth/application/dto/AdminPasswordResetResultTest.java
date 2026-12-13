package com.menta.auth.application.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AdminPasswordResetResultTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-12-13T16:00:00Z");
    private static final String LINK = "https://menta.example/restablecer-contrasena/secret-token";

    @Test
    void an_emailed_result_has_no_link() {
        AdminPasswordResetResult result = AdminPasswordResetResult.emailed(PasswordResetKind.ACTIVATION, EXPIRES_AT);

        assertThat(result.delivery()).isEqualTo(PasswordResetDelivery.EMAIL);
        assertThat(result.kind()).isEqualTo(PasswordResetKind.ACTIVATION);
        assertThat(result.expiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(result.link()).isNull();
    }

    @Test
    void a_linked_result_carries_the_link_but_never_prints_it() {
        AdminPasswordResetResult result =
            AdminPasswordResetResult.linked(PasswordResetKind.PASSWORD_RESET, EXPIRES_AT, LINK);

        assertThat(result.delivery()).isEqualTo(PasswordResetDelivery.LINK);
        assertThat(result.link()).isEqualTo(LINK);
        assertThat(result.toString()).doesNotContain("secret-token").contains("PASSWORD_RESET").contains("LINK");
    }

    @Test
    void the_link_must_match_the_delivery() {
        assertThatThrownBy(() -> new AdminPasswordResetResult(
            PasswordResetDelivery.EMAIL, PasswordResetKind.ACTIVATION, EXPIRES_AT, LINK))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AdminPasswordResetResult.linked(PasswordResetKind.ACTIVATION, EXPIRES_AT, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AdminPasswordResetResult.linked(PasswordResetKind.ACTIVATION, EXPIRES_AT, " "))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(new AdminPasswordResetResult(
            PasswordResetDelivery.EMAIL, PasswordResetKind.ACTIVATION, EXPIRES_AT, " ").link()).isBlank();
    }

    @Test
    void every_component_but_the_link_is_required() {
        assertThatThrownBy(() -> AdminPasswordResetResult.emailed(null, EXPIRES_AT))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AdminPasswordResetResult.emailed(PasswordResetKind.ACTIVATION, null))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AdminPasswordResetResult(null, PasswordResetKind.ACTIVATION, EXPIRES_AT, null))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void the_command_requires_every_component() {
        UUID id = UUID.randomUUID();
        assertThat(new AdminPasswordResetCommand(id, id, PasswordResetDelivery.LINK).delivery())
            .isEqualTo(PasswordResetDelivery.LINK);
        assertThatThrownBy(() -> new AdminPasswordResetCommand(null, id, PasswordResetDelivery.LINK))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AdminPasswordResetCommand(id, null, PasswordResetDelivery.LINK))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AdminPasswordResetCommand(id, id, null))
            .isInstanceOf(NullPointerException.class);
    }
}
