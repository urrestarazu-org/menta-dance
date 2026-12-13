package com.menta.billing.application.port.out;

import com.menta.billing.application.dto.PhysicalSessionInfo;
import java.util.Collection;
import java.util.Map;

/**
 * Cross-module read port toward Physical's sessions (#924): says which class each session id of a purchase is, so
 * the administrator sees a course and a date instead of an opaque id. {@code api:app} implements it by calling
 * Physical's entry port directly, the same composition as {@link PhysicalCourseAvailabilityPort}: a plain Java
 * call, never HTTP or a shared schema.
 */
public interface PhysicalSessionLookupPort {

    /**
     * Resolves the given sessions in one batch, however many ids are asked.
     *
     * <p>The result is immutable and keyed by the exact id string of the input. An id that cannot be resolved
     * (unknown or malformed) is simply absent; it is never an error. An empty input returns an empty map. The
     * method throws only for an infrastructure failure.
     *
     * @param sessionIds the session ids to resolve; must not be {@code null}
     * @return the resolved sessions keyed by input id, never {@code null}
     */
    Map<String, PhysicalSessionInfo> findSessions(Collection<String> sessionIds);
}
