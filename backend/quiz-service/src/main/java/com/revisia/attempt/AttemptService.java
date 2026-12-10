package com.revisia.attempt;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.revisia.auth.UserRepository;
import com.revisia.common.ApiException;
import com.revisia.quiz.Question;
import com.revisia.quiz.QuestionRepository;
import com.revisia.quiz.Quiz;
import com.revisia.quiz.QuizRepository;

@Service
public class AttemptService {

    private static final Logger log = LoggerFactory.getLogger(AttemptService.class);

    private final AttemptRepository attempts;
    private final AttemptAnswerRepository answers;
    private final QuizRepository quizzes;
    private final QuestionRepository questions;
    private final UserRepository users;

    public AttemptService(AttemptRepository attempts, AttemptAnswerRepository answers, QuizRepository quizzes,
                          QuestionRepository questions, UserRepository users) {
        this.attempts = attempts;
        this.answers = answers;
        this.quizzes = quizzes;
        this.questions = questions;
        this.users = users;
    }

    public record QuestionResult(Long questionId, String questionText, String chosenOption, String correctOption,
                                 boolean correct, String explanation) {}

    public record AttemptResult(Long attemptId, Long quizId, String quizTitle, int score, int total,
                                double noteSur20, double percentage, List<QuestionResult> details) {}

    public record AttemptSummary(Long attemptId, Long quizId, String quizTitle, int score, int total,
                                 double noteSur20) {}

    /**
     * Corrige et enregistre une tentative. Les questions sans réponse comptent comme fausses
     * (total = nombre de questions du quiz), mais seules les réponses données sont stockées.
     */
    @Transactional
    public AttemptResult submit(Long studentId, AttemptRequest request) {
        Quiz quiz = quizzes.findById(request.quizId())
                .orElseThrow(() -> ApiException.notFound("Quiz introuvable"));
        if (!quiz.isPublished()) {
            throw ApiException.badRequest("Ce quiz n'est pas publié");
        }
        Map<Long, Question> quizQuestions = questions.findByQuiz_IdOrderByIdAsc(quiz.getId()).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        if (quizQuestions.isEmpty()) {
            throw ApiException.badRequest("Ce quiz ne contient aucune question");
        }

        Map<Long, String> chosen = new HashMap<>();
        Set<Long> seen = new HashSet<>();
        for (AnswerDto a : request.answers()) {
            if (!quizQuestions.containsKey(a.questionId())) {
                throw ApiException.badRequest("La question " + a.questionId() + " n'appartient pas à ce quiz");
            }
            if (!seen.add(a.questionId())) {
                throw ApiException.badRequest("Réponse en double pour la question " + a.questionId());
            }
            chosen.put(a.questionId(), a.chosenOption().toUpperCase());
        }

        int total = quizQuestions.size();
        int score = (int) chosen.entrySet().stream()
                .filter(e -> e.getValue().equals(quizQuestions.get(e.getKey()).getCorrectOption()))
                .count();

        Attempt attempt = attempts.save(new Attempt(quiz, users.getReferenceById(studentId), score, total));
        List<QuestionResult> details = quizQuestions.values().stream()
                .sorted((q1, q2) -> q1.getId().compareTo(q2.getId()))
                .map(q -> {
                    String c = chosen.get(q.getId());
                    boolean ok = q.getCorrectOption().equals(c);
                    if (c != null) {
                        answers.save(new AttemptAnswer(attempt, q, c, ok));
                    }
                    return new QuestionResult(q.getId(), q.getText(), c, q.getCorrectOption(), ok, q.getExplanation());
                })
                .toList();

        log.info("Tentative {} : étudiant {} quiz {} -> {}/{}", attempt.getId(), studentId, quiz.getId(), score, total);
        return new AttemptResult(attempt.getId(), quiz.getId(), quiz.getTitle(), score, total,
                noteSur20(score, total), Math.round(score * 1000.0 / total) / 10.0, details);
    }

    @Transactional(readOnly = true)
    public List<AttemptSummary> forStudent(Long studentId) {
        return attempts.findByStudentWithQuiz(studentId).stream()
                .map(a -> new AttemptSummary(a.getId(), a.getQuiz().getId(), a.getQuiz().getTitle(),
                        a.getScore(), a.getTotal(), noteSur20(a.getScore(), a.getTotal())))
                .toList();
    }

    static double noteSur20(int score, int total) {
        return total == 0 ? 0 : Math.round(score * 200.0 / total) / 10.0;
    }
}
