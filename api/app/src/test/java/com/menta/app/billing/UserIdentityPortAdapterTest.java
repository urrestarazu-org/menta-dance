package com.menta.app.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.menta.auth.application.port.in.ResolveUserDisplayNamesUseCase;
import com.menta.shared.auth.UserIdentity;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The adapter only bridges the shared port to auth's application use case, in one call. */
class UserIdentityPortAdapterTest {

    private final ResolveUserDisplayNamesUseCase resolve = mock(ResolveUserDisplayNamesUseCase.class);
    private final UserIdentityPortAdapter adapter = new UserIdentityPortAdapter(resolve);

    @Test
    void resolves_every_buyer_with_a_single_call_to_the_auth_use_case() {
        UUID ana = UUID.randomUUID();
        List<UUID> ids = List.of(ana);
        when(resolve.resolveIdentities(ids)).thenReturn(Map.of(ana, new UserIdentity("Ana Perez", "ana@example.com")));

        assertThat(adapter.identitiesOf(ids)).containsOnly(
            Map.entry(ana, new UserIdentity("Ana Perez", "ana@example.com")));
        verify(resolve).resolveIdentities(ids);
        verifyNoMoreInteractions(resolve);
    }
}
