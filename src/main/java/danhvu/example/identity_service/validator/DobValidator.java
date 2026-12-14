package danhvu.example.identity_service.validator;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class DobValidator implements ConstraintValidator<DobConstraint, Date> {
    private int minimumAge;

    @Override
    public void initialize(DobConstraint constraint) {
        minimumAge = constraint.min();
    }

    @Override
    public boolean isValid(Date value, ConstraintValidatorContext context) {
        if (value == null) return true;
        LocalDate birthday = value.toInstant().atZone(ZoneOffset.UTC).toLocalDate();
        return !birthday.isAfter(LocalDate.now(ZoneOffset.UTC).minusYears(minimumAge));
    }
}
