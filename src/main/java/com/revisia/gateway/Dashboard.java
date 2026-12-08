package com.revisia.gateway;

import java.util.List;

/**
 * Quiz statistics. average = mean grade out of 20 (null if there is no attempt).
 * worstQuestions = questions sorted by decreasing error rate.
 */
public record Dashboard(Integer attempts, Double average, List<QuestionStat> worstQuestions) {
}
