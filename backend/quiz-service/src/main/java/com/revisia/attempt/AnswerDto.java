package com.revisia.attempt;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Réponse d'un étudiant à une question : lettre A, B, C ou D. */
public record AnswerDto(
        @NotNull Long questionId,
        @NotNull @Pattern(regexp = "[ABCDabcd]", message = "doit être A, B, C ou D") String chosenOption) {
}
