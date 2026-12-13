package com.menta.auth.application.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class UpdateUserProfileCommandTest {

    @Test
    void rejects_a_missing_component() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> new UpdateUserProfileCommand(null, id, "A", "B"))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new UpdateUserProfileCommand(id, null, "A", "B"))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new UpdateUserProfileCommand(id, id, null, "B"))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new UpdateUserProfileCommand(id, id, "A", null))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void never_prints_the_names() {
        UpdateUserProfileCommand command =
            new UpdateUserProfileCommand(UUID.randomUUID(), UUID.randomUUID(), "Ada", "Lovelace");

        assertThat(command.toString()).doesNotContain("Ada").doesNotContain("Lovelace");
    }
}
