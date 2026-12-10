package com.revisia.gateway;

import java.util.List;

/**
 * Statistiques d'un quiz. average = moyenne des notes ramenées sur 20 (null si aucune tentative).
 * worstQuestions = questions triées par taux d'erreur décroissant.
 */
public record Dashboard(Integer attempts, Double average, List<QuestionStat> worstQuestions) {
}
