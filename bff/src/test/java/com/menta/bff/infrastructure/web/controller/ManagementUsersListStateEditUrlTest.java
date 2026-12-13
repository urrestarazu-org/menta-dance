package com.menta.bff.infrastructure.web.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ManagementUsersListState.editUrl")
class ManagementUsersListStateEditUrlTest {

    private static final String ID = "5b6f7c8e-1d2a-4e3b-9c4d-0a1b2c3d4e5f";

    @Test
    @DisplayName("is the edit page of the account carrying the list state as filterRole, q and page")
    void carriesTheState() {
        ManagementUsersListState state = ManagementUsersListState.of("ADMIN", "ada & co", "2");

        assertThat(state.editUrl(ID))
                .isEqualTo("/gestion/usuarios/" + ID + "/editar?filterRole=ADMIN&q=ada%20%26%20co&page=2");
    }

    @Test
    @DisplayName("without state it is the bare edit path")
    void withoutState() {
        assertThat(ManagementUsersListState.of(null, null, null).editUrl(ID))
                .isEqualTo("/gestion/usuarios/" + ID + "/editar");
    }

    @Test
    @DisplayName("an id that is not a canonical UUID has no edit page, so it yields the list")
    void notAnId() {
        assertThat(ManagementUsersListState.of(null, null, null).editUrl("../x")).isEqualTo("/gestion/usuarios");
        assertThat(ManagementUsersListState.of(null, null, null).editUrl(null)).isEqualTo("/gestion/usuarios");
    }
}
