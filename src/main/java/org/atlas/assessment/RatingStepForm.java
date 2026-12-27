package org.atlas.assessment;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Form DTO for one rating step (3 required statements on a 1-5 scale).
 */
public class RatingStepForm {

    @NotNull(message = "Please choose a rating from 1 to 5.")
    @Min(value = 1, message = "Rating must be between 1 and 5.")
    @Max(value = 5, message = "Rating must be between 1 and 5.")
    private Integer r1;

    @NotNull(message = "Please choose a rating from 1 to 5.")
    @Min(value = 1, message = "Rating must be between 1 and 5.")
    @Max(value = 5, message = "Rating must be between 1 and 5.")
    private Integer r2;

    @NotNull(message = "Please choose a rating from 1 to 5.")
    @Min(value = 1, message = "Rating must be between 1 and 5.")
    @Max(value = 5, message = "Rating must be between 1 and 5.")
    private Integer r3;

    public Integer getR1() {
        return r1;
    }

    public void setR1(Integer r1) {
        this.r1 = r1;
    }

    public Integer getR2() {
        return r2;
    }

    public void setR2(Integer r2) {
        this.r2 = r2;
    }

    public Integer getR3() {
        return r3;
    }

    public void setR3(Integer r3) {
        this.r3 = r3;
    }

    public Integer getValueAt(int index) {
        return switch (index) {
            case 0 -> r1;
            case 1 -> r2;
            case 2 -> r3;
            default -> null;
        };
    }

    public void setValueAt(int index, Integer value) {
        switch (index) {
            case 0 -> this.r1 = value;
            case 1 -> this.r2 = value;
            case 2 -> this.r3 = value;
            default -> {
                // Only 3 statements per rating page
            }
        }
    }
}
