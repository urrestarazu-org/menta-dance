package com.menta.bff.application.usecase;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The plans a trial can be granted on (#371): the current public catalog, or the fact that it could not be read.
 *
 * @param plans       the plans, in the catalog's order; empty when there are none or they could not be read
 * @param unavailable whether the catalog could not be read
 */
public record TrialPlansView(List<Plan> plans, boolean unavailable) {

    /** The plans as the form's {@code <select>} options: id to name, in order. */
    public Map<String, String> options() {
        Map<String, String> options = new LinkedHashMap<>();
        plans.forEach(plan -> options.put(plan.id(), plan.name()));
        return options;
    }

    /**
     * One plan.
     *
     * @param id   plan identifier
     * @param name plan name
     */
    public record Plan(String id, String name) {
    }
}
