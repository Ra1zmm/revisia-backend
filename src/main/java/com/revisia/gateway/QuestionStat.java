package com.revisia.gateway;

/** Error rate of one question (0.0 to 1.0). */
public record QuestionStat(Long questionId, String questionText, Double errorRate) {
}
