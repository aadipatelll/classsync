package com.classsync.course;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A rule across two fields. The error is attached to endTime so the UI can show it next to that input. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = EndAfterStart.Validator.class)
public @interface EndAfterStart {

    String message() default "must be after the start time";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EndAfterStart, CourseInput> {

        @Override
        public boolean isValid(CourseInput input, ConstraintValidatorContext context) {
            if (input.startTime() == null || input.endTime() == null) {
                return true; // @NotNull already reports a missing time
            }
            if (input.endTime().isAfter(input.startTime())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("endTime")
                    .addConstraintViolation();
            return false;
        }
    }
}
