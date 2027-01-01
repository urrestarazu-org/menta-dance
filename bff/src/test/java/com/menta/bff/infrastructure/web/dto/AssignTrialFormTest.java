package com.menta.bff.infrastructure.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.menta.bff.application.usecase.AssignTrialSubscriptionUseCase;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The trial form's duration (#371). Bean Validation needs a literal pattern, so these tests pin that the pattern
 * accepts exactly 1 to {@link AssignTrialSubscriptionUseCase#MAX_TRIAL_DAYS} and that the message names the same
 * maximum: changing one without the others fails here.
 */
@DisplayName("AssignTrialForm")
class AssignTrialFormTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static AssignTrialForm form(String days) {
        AssignTrialForm form = new AssignTrialForm();
        form.setPlanId("1b2c3d4e-1d2a-4e3b-9c4d-5b6f7c8e9f00");
        form.setDays(days);
        form.setReason("Evaluación");
        return form;
    }

    private static Set<String> daysErrors(String days) {
        return validator.validateProperty(form(days), "days").stream().map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("the pattern accepts exactly the whole numbers from 1 to the maximum")
    void patternMatchesTheConstant() {
        int max = AssignTrialSubscriptionUseCase.MAX_TRIAL_DAYS;
        IntStream.rangeClosed(-5, 1000).forEach(days -> assertThat(daysErrors(String.valueOf(days)).isEmpty())
                .as("%d days", days).isEqualTo(days >= 1 && days <= max));
    }

    @Test
    @DisplayName("the message names the same maximum as the constant")
    void messageMatchesTheConstant() {
        assertThat(daysErrors("0")).containsExactly(AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE);
        assertThat(AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE)
                .contains(" " + AssignTrialSubscriptionUseCase.MAX_TRIAL_DAYS + " ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "180", " 7 "})
    @DisplayName("the bounds are accepted")
    void bounds(String days) {
        assertThat(validator.validate(form(days))).isEmpty();
        assertThat(form(days).daysValue()).isBetween(1, 180);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "181", "abc", "", "1.5", "+7", "007", "-1"})
    @DisplayName("anything else is rejected with the one message")
    void rejected(String days) {
        assertThat(daysErrors(days)).containsExactly("La prueba puede durar entre 1 y 180 días.");
    }

    @Test
    @DisplayName("an absent duration, plan or reason is rejected, and an overlong reason too")
    void requiredFields() {
        AssignTrialForm form = new AssignTrialForm();
        form.setReason("x".repeat(501));

        assertThat(validator.validate(form)).extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("planId", "days", "reason");
        assertThat(daysErrors(null)).containsExactly(AssignTrialSubscriptionUseCase.TRIAL_DAYS_MESSAGE);
    }
}
