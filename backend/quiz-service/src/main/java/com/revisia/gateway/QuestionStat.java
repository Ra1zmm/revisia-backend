package com.revisia.gateway;

/** Taux d'erreur d'une question (0.0 à 1.0). */
public record QuestionStat(Long questionId, String questionText, Double errorRate) {
}
