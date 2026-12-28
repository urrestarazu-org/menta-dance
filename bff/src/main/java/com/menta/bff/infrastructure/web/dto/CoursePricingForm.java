package com.menta.bff.infrastructure.web.dto;

import com.menta.bff.application.dto.CoursePricingChange;
import com.menta.bff.application.usecase.CoursePricingView;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Form of the pricing screen of a physical course, {@code POST /gestion/cursos-presenciales/{courseId}/precio}
 * (#369): the monthly price, the surcharge of a class bought alone and the reason of the change.
 *
 * <p>The constraints mirror the Billing API's ({@code UpdatePhysicalCoursePricingRequest}: price of zero or more,
 * surcharge present and more than zero, reason required) and the columns it stores them in
 * ({@code DECIMAL(10,2)} and {@code DECIMAL(5,2)}), so the user gets Spanish errors next to the field without a
 * round trip; the API stays authoritative. The amounts travel as text, with a comma or a point as the decimal
 * separator, and are checked with a pattern, so a malformed value is one Spanish message instead of a binding
 * failure. The currency is not a field: the academy charges in pesos only and the adapter always sends
 * {@code ARS}.
 * </p>
 */
@Getter
@NoArgsConstructor
public class CoursePricingForm {

    /** Longest reason, a cap of this screen only (the API has none). */
    public static final int MAX_REASON_LENGTH = 500;

    private static final String PRICE_FORMAT = "([0-9]{1,8}([.,][0-9]{1,2})?)?";
    private static final String PERCENT_FORMAT = "([0-9]{1,3}([.,][0-9]{1,2})?)?";

    @NotBlank(message = "Ingresá el precio mensual")
    @Pattern(regexp = PRICE_FORMAT,
            message = "Ingresá un precio mensual de cero o más, con hasta dos decimales")
    private String monthlyPrice;

    @NotBlank(message = "Ingresá el recargo por clase individual")
    @Pattern(regexp = PERCENT_FORMAT,
            message = "Ingresá un porcentaje válido, de hasta 999,99, con hasta dos decimales")
    private String individualSurchargePercent;

    @NotBlank(message = "Ingresá el motivo del cambio")
    @Size(max = MAX_REASON_LENGTH, message = "El motivo no puede superar los " + MAX_REASON_LENGTH + " caracteres")
    private String reason;

    /**
     * Prefills the form with the published pricing, or leaves it empty when there is none.
     *
     * @param pricing the pricing screen's view
     * @return the form; the reason is always empty, each change has its own
     */
    public static CoursePricingForm from(CoursePricingView pricing) {
        CoursePricingForm form = new CoursePricingForm();
        if (pricing.published()) {
            form.monthlyPrice = pricing.monthlyPrice().setScale(2, RoundingMode.HALF_UP).toPlainString();
            form.individualSurchargePercent =
                    pricing.individualSurchargePercent().stripTrailingZeros().toPlainString();
        }
        return form;
    }

    /** Only judged when the surcharge is readable: an unreadable one has its own message. */
    @AssertTrue(message = "El recargo por clase individual debe ser mayor a cero")
    public boolean isIndividualSurchargePercentPositive() {
        BigDecimal percent = parse(individualSurchargePercent, PERCENT_FORMAT);
        return percent == null || percent.signum() > 0;
    }

    /**
     * Builds the publication request.
     *
     * @return the command; only meaningful once the form validated
     */
    public CoursePricingChange toChange() {
        return new CoursePricingChange(parse(monthlyPrice, PRICE_FORMAT),
                parse(individualSurchargePercent, PERCENT_FORMAT), reason);
    }

    public void setMonthlyPrice(String monthlyPrice) {
        this.monthlyPrice = monthlyPrice == null ? null : monthlyPrice.strip();
    }

    public void setIndividualSurchargePercent(String individualSurchargePercent) {
        this.individualSurchargePercent =
                individualSurchargePercent == null ? null : individualSurchargePercent.strip();
    }

    public void setReason(String reason) {
        this.reason = reason == null ? null : reason.strip();
    }

    /** The amount, or {@code null} while the text is empty or not an amount of that format. */
    private static BigDecimal parse(String text, String format) {
        if (text == null || text.isEmpty() || !text.matches(format)) {
            return null;
        }
        return new BigDecimal(text.replace(',', '.'));
    }
}
