package com.menta.bff.application.dto;

import java.math.BigDecimal;

/**
 * What the management form publishes as the pricing of a course. The currency is not part of it: the academy
 * charges in pesos only, so the adapter always sends {@code ARS}.
 *
 * @param monthlyPrice               price of the whole month, zero or more
 * @param individualSurchargePercent percentage added when one class is bought alone, more than zero (the API
 *                                   decides)
 * @param reason                     why the pricing changes, required: it stays in the audit trail
 */
public record CoursePricingChange(BigDecimal monthlyPrice, BigDecimal individualSurchargePercent, String reason) {
}
