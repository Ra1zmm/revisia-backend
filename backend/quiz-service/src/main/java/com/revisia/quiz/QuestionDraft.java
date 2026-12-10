package com.revisia.quiz;

/** Question proposée par ai-service (reçue via gRPC), avant enregistrement en base. */
public record QuestionDraft(String text, String optionA, String optionB, String optionC, String optionD,
                            String correctOption, String explanation) {
}
