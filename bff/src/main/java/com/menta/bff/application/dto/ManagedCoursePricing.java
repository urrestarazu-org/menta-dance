package com.menta.bff.application.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The published pricing of a physical course as the Billing API reports it
 * ({@code PhysicalCoursePricingResponse}), complete: unlike {@link PhysicalCoursePricing}, which the public class
 * page reads, it carries the surcharge, the version and the moment of the last change that the management screen
 * shows and edits.
 *
 * @param courseId                   course identifier
 * @param monthlyPrice               price of the whole month
 * @param currency                   ISO 4217 currency code
 * @param individualSurchargePercent percentage added to the share of the month when one class is bought alone
 * @param version                    number of the published version, starting at 1
 * @param updatedAt                  when this version was published, in UTC
 */
public record ManagedCoursePricing(
        String courseId, BigDecimal monthlyPrice, String currency, BigDecimal individualSurchargePercent,
        int version, Instant updatedAt) {
}
