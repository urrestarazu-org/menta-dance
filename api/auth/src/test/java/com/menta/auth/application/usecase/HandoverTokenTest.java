package com.menta.auth.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class HandoverTokenTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-12-13T16:00:00Z");

    @Test
    void carries_the_raw_token_but_never_prints_it() {
        HandoverToken token = new HandoverToken("raw-secret", EXPIRES_AT);

        assertThat(token.rawToken()).isEqualTo("raw-secret");
        assertThat(token.expiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(token.toString()).doesNotContain("raw-secret").contains(EXPIRES_AT.toString());
    }

    @Test
    void requires_both_components() {
        assertThatThrownBy(() -> new HandoverToken(null, EXPIRES_AT)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new HandoverToken("raw", null)).isInstanceOf(NullPointerException.class);
    }
}
