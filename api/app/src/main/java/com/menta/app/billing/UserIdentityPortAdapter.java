package com.menta.app.billing;

import com.menta.auth.application.port.in.ResolveUserDisplayNamesUseCase;
import com.menta.shared.auth.UserIdentity;
import com.menta.shared.auth.UserIdentityPort;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Implements the {@link UserIdentityPort} that Billing's admin inbox of purchases in exception consumes (#924) by
 * calling {@code auth}'s application entry point with a plain Java call inside {@code api:app}: never HTTP, never
 * {@code auth}'s infrastructure or database (ADR-0020). Every buyer is resolved in one call.
 */
@Component
@RequiredArgsConstructor
public class UserIdentityPortAdapter implements UserIdentityPort {

    private final ResolveUserDisplayNamesUseCase resolveUserDisplayNames;

    @Override
    public Map<UUID, UserIdentity> identitiesOf(Collection<UUID> userIds) {
        return resolveUserDisplayNames.resolveIdentities(userIds);
    }
}
