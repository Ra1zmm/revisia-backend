package com.revisia.gateway;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.revisia.common.ApiException;
import com.revisia.quiz.Quiz;
import com.revisia.quiz.QuizRepository;

/** Statistiques calculées en SQL paramétré sur attempts, attempt_answers et questions. */
@Service
public class DashboardService {

    private static final int WORST_LIMIT = 5;

    private final NamedParameterJdbcTemplate jdbc;
    private final QuizRepository quizzes;

    public DashboardService(NamedParameterJdbcTemplate jdbc, QuizRepository quizzes) {
        this.jdbc = jdbc;
        this.quizzes = quizzes;
    }

    @Transactional(readOnly = true)
    public Dashboard forQuiz(Long quizId, Long teacherId) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz introuvable"));
        if (!quiz.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("Ce quiz appartient à un autre enseignant");
        }
        Map<String, Long> params = Map.of("quizId", quizId);

        Map<String, Object> agg = jdbc.queryForMap("""
                SELECT COUNT(*) AS nb,
                       ROUND(AVG(CASE WHEN total > 0 THEN score * 20.0 / total END), 2) AS avg20
                FROM attempts WHERE quiz_id = :quizId
                """, params);
        int attempts = ((Number) agg.get("nb")).intValue();
        Double average = agg.get("avg20") == null ? null : ((Number) agg.get("avg20")).doubleValue();

        List<QuestionStat> worst = jdbc.query("""
                SELECT q.id, q.text,
                       ROUND(AVG(CASE WHEN aa.is_correct THEN 0.0 ELSE 1.0 END), 4) AS error_rate
                FROM questions q
                JOIN attempt_answers aa ON aa.question_id = q.id
                JOIN attempts a ON a.id = aa.attempt_id AND a.quiz_id = q.quiz_id
                WHERE q.quiz_id = :quizId
                GROUP BY q.id, q.text
                ORDER BY error_rate DESC, q.id
                LIMIT %d
                """.formatted(WORST_LIMIT), params,
                (rs, i) -> new QuestionStat(rs.getLong("id"), rs.getString("text"), rs.getDouble("error_rate")));

        return new Dashboard(attempts, average, worst);
    }
}
