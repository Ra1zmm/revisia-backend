package com.revisia.attempt;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Quiz submission. No score is accepted from the client: it is recomputed on the server. */
public record AttemptRequest(
        @NotNull Long quizId,
        @NotEmpty @Size(max = 200) List<@Valid @NotNull AnswerDto> answers) {
}
