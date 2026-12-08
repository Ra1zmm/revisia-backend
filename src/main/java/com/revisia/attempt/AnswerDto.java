package com.revisia.attempt;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A student's answer to one question: letter A, B, C or D. */
public record AnswerDto(
        @NotNull Long questionId,
        @NotNull @Pattern(regexp = "[ABCDabcd]", message = "must be A, B, C or D") String chosenOption) {
}
