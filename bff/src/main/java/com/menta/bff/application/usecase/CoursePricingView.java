package com.menta.bff.application.usecase;

import java.math.BigDecimal;

/**
 * View model of the pricing screen of a physical course: the course and, when one was published, its pricing.
 * When none was, {@code published} is {@code false} and every pricing field is {@code null}.
 *
 * @param courseId                   course identifier
 * @param courseTitle                course name
 * @param professorName              free-text name of the instructor
 * @param scheduleLabel              Spanish label of the weekly schedule in the academy's zone, e.g.
 *                                   {@code "Martes 22:00"}
 * @param published                  whether the course has a published pricing
 * @param monthlyPrice               price of the whole month, to prefill the form
 * @param monthlyPriceLabel          the price as the academy words it, e.g. {@code "$ 25.000,50"}
 * @param currency                   ISO 4217 currency code
 * @param individualSurchargePercent surcharge of a class bought alone, in percent, to prefill the form
 * @param version                    number of the published version
 * @param updatedAtLabel             when it was published, in the academy's zone
 */
public record CoursePricingView(
        String courseId, String courseTitle, String professorName, String scheduleLabel, boolean published,
        BigDecimal monthlyPrice, String monthlyPriceLabel, String currency, BigDecimal individualSurchargePercent,
        Integer version, String updatedAtLabel) {
}
