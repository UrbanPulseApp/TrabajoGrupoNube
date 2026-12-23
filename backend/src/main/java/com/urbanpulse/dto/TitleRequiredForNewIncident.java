package com.urbanpulse.dto;

import javax.validation.Constraint;
import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;
import javax.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The title names the incident, so it is only required when the report creates one. The error is
 * reported on the {@code title} field, like any other field error.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = TitleRequiredForNewIncident.Validator.class)
public @interface TitleRequiredForNewIncident {

    String message() default "El título es obligatorio";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TitleRequiredForNewIncident, CreateReportRequest> {

        @Override
        public boolean isValid(CreateReportRequest request, ConstraintValidatorContext context) {
            boolean valid = request.getTargetIncidentId() != null
                    || (request.getTitle() != null && !request.getTitle().trim().isEmpty());
            if (!valid) {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                        .addPropertyNode("title")
                        .addConstraintViolation();
            }
            return valid;
        }
    }
}
