package com.revisia.attempt;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Soumission d'un quiz. Aucun score n'est accepté du client : il est recalculé côté serveur. */
public record AttemptRequest(
        @NotNull Long quizId,
        @NotEmpty @Size(max = 200) List<@Valid @NotNull AnswerDto> answers) {
}
