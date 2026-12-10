package com.revisia.quiz;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.revisia.auth.AuthUser;
import com.revisia.auth.UserRepository;
import com.revisia.common.ApiException;
import com.revisia.course.Course;
import com.revisia.course.CourseRepository;
import com.revisia.notif.NotificationService;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Cycle de vie d'un quiz : EN_GENERATION -> BROUILLON (ou ECHEC) -> PUBLIE.
 * Principe : l'IA propose, l'enseignant décide. Seul {@link #publish} passe un quiz en PUBLIE.
 */
@Service
public class QuizService {

    private static final Logger log = LoggerFactory.getLogger(QuizService.class);

    private final QuizRepository quizzes;
    private final QuestionRepository questions;
    private final CourseRepository courses;
    private final UserRepository users;
    private final NotificationService notifications;

    public QuizService(QuizRepository quizzes, QuestionRepository questions, CourseRepository courses,
                       UserRepository users, NotificationService notifications) {
        this.quizzes = quizzes;
        this.questions = questions;
        this.courses = courses;
        this.users = users;
        this.notifications = notifications;
    }

    // ------------------------------------------------------------------ DTO

    public record QuizDto(Long id, Long courseId, Long teacherId, String title, String status, long questionCount) {}

    /** correctOption et explanation sont null (donc absents du JSON) pour un étudiant. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record QuestionDto(Long id, Long quizId, String text, String optionA, String optionB, String optionC,
                              String optionD, String correctOption, String explanation) {
        static QuestionDto of(Question q, boolean withAnswer) {
            return new QuestionDto(q.getId(), q.getQuiz().getId(), q.getText(), q.getOptionA(), q.getOptionB(),
                    q.getOptionC(), q.getOptionD(),
                    withAnswer ? q.getCorrectOption() : null, withAnswer ? q.getExplanation() : null);
        }
    }

    public record QuestionUpdateRequest(
            @NotBlank @Size(max = 1000) String text,
            @NotBlank @Size(max = 255) String optionA,
            @NotBlank @Size(max = 255) String optionB,
            @NotBlank @Size(max = 255) String optionC,
            @NotBlank @Size(max = 255) String optionD,
            @NotBlank @Pattern(regexp = "[ABCDabcd]", message = "doit être A, B, C ou D") String correctOption,
            @Size(max = 2000) String explanation) {}

    /** Données lues dans la transaction et transmises au traitement asynchrone. */
    public record PendingGeneration(Long quizId, Long teacherId, String quizTitle, String courseTitle,
                                    String courseContent, String difficulty, int questionCount) {}

    // ------------------------------------------------------------------ génération

    @Transactional
    public PendingGeneration createPending(Long teacherId, Long courseId, String title, int questionCount) {
        Course course = courses.findById(courseId).orElseThrow(() -> ApiException.notFound("Cours introuvable"));
        if (!course.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("Ce cours appartient à un autre enseignant");
        }
        if (course.getContent() == null || course.getContent().isBlank()) {
            throw ApiException.badRequest("Le cours ne contient pas de texte exploitable");
        }
        String quizTitle = (title == null || title.isBlank()) ? "Quiz - " + course.getTitle() : title.trim();
        if (quizTitle.length() > 255) {
            quizTitle = quizTitle.substring(0, 255);
        }
        Quiz quiz = quizzes.save(new Quiz(course, users.getReferenceById(teacherId), quizTitle));
        log.info("Quiz {} créé en EN_GENERATION pour le cours {}", quiz.getId(), courseId);
        return new PendingGeneration(quiz.getId(), teacherId, quizTitle, course.getTitle(), course.getContent(),
                course.getDifficulty(), questionCount);
    }

    /** Enregistre les questions générées et passe le quiz en BROUILLON (jamais en PUBLIE). */
    @Transactional
    public void saveGenerated(Long quizId, List<QuestionDraft> generated) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz introuvable"));
        if (!Quiz.EN_GENERATION.equals(quiz.getStatus())) {
            log.warn("Quiz {} n'est plus EN_GENERATION ({}), résultat ignoré", quizId, quiz.getStatus());
            return;
        }
        for (QuestionDraft g : generated) {
            questions.save(new Question(quiz, g.text(), g.optionA(), g.optionB(), g.optionC(), g.optionD(),
                    g.correctOption(), g.explanation()));
        }
        quiz.setStatus(Quiz.BROUILLON);
        notifications.notify(quiz.getTeacherId(), quizId, "Le quiz « " + quiz.getTitle() + " » a été généré ("
                + generated.size() + " questions). Vérifiez-le puis publiez-le.");
        log.info("Quiz {} : {} questions enregistrées, statut BROUILLON", quizId, generated.size());
    }

    @Transactional
    public void markFailed(Long quizId, String reason, String status) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz introuvable"));
        quiz.setStatus(status);
        notifications.notify(quiz.getTeacherId(), quizId,
                "La génération du quiz « " + quiz.getTitle() + " » a échoué : " + reason);
        log.warn("Quiz {} : génération échouée ({}), statut {}", quizId, reason, status);
    }

    /** Au démarrage, aucune génération ne peut être en cours : on libère les quiz restés bloqués. */
    @Transactional
    public int failStuckGenerations() {
        return quizzes.updateStatus(Quiz.EN_GENERATION, Quiz.ECHEC);
    }

    // ------------------------------------------------------------------ enseignant

    @Transactional
    public QuizDto publish(Long quizId, Long teacherId) {
        Quiz quiz = ownedQuiz(quizId, teacherId);
        if (!Quiz.BROUILLON.equals(quiz.getStatus())) {
            throw ApiException.conflict("Seul un quiz BROUILLON peut être publié (statut actuel : " + quiz.getStatus() + ")");
        }
        long count = questions.countByQuiz_Id(quizId);
        if (count == 0) {
            throw ApiException.conflict("Impossible de publier un quiz sans question");
        }
        quiz.setStatus(Quiz.PUBLIE);
        log.info("Quiz {} publié par l'enseignant {}", quizId, teacherId);
        return toDto(quiz, count);
    }

    @Transactional(readOnly = true)
    public List<QuizDto> byTeacher(Long teacherId) {
        return toDtos(quizzes.findByTeacher_IdOrderByIdDesc(teacherId));
    }

    @Transactional
    public QuestionDto updateQuestion(Long questionId, Long teacherId, QuestionUpdateRequest req) {
        Question q = editableQuestion(questionId, teacherId);
        q.update(req.text().trim(), req.optionA().trim(), req.optionB().trim(), req.optionC().trim(),
                req.optionD().trim(), req.correctOption().toUpperCase(),
                req.explanation() == null ? null : req.explanation().trim());
        return QuestionDto.of(q, true);
    }

    @Transactional
    public void deleteQuestion(Long questionId, Long teacherId) {
        questions.delete(editableQuestion(questionId, teacherId));
    }

    // ------------------------------------------------------------------ lecture

    @Transactional(readOnly = true)
    public List<QuizDto> published() {
        return toDtos(quizzes.findByStatusOrderByIdDesc(Quiz.PUBLIE));
    }

    /** Enseignant propriétaire : questions + réponses. Étudiant : quiz publié, sans réponses. */
    @Transactional(readOnly = true)
    public List<QuestionDto> questions(Long quizId, AuthUser user) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz introuvable"));
        boolean owner = user.isTeacher() && quiz.getTeacherId().equals(user.id());
        if (!owner && !(user.isStudent() && quiz.isPublished())) {
            throw ApiException.forbidden("Vous n'avez pas accès à ce quiz");
        }
        return questions.findByQuiz_IdOrderByIdAsc(quizId).stream().map(q -> QuestionDto.of(q, owner)).toList();
    }

    // ------------------------------------------------------------------ utilitaires

    private Quiz ownedQuiz(Long quizId, Long teacherId) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz introuvable"));
        if (!quiz.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("Ce quiz appartient à un autre enseignant");
        }
        return quiz;
    }

    /** Modification autorisée uniquement en BROUILLON : un quiz publié a peut-être déjà des tentatives. */
    private Question editableQuestion(Long questionId, Long teacherId) {
        Question q = questions.findById(questionId).orElseThrow(() -> ApiException.notFound("Question introuvable"));
        Quiz quiz = q.getQuiz();
        if (!quiz.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("Cette question appartient au quiz d'un autre enseignant");
        }
        if (!Quiz.BROUILLON.equals(quiz.getStatus())) {
            throw ApiException.conflict("Seules les questions d'un quiz BROUILLON sont modifiables (statut : " + quiz.getStatus() + ")");
        }
        return q;
    }

    private List<QuizDto> toDtos(List<Quiz> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> counts = questions.countByQuizIds(list.stream().map(Quiz::getId).toList()).stream()
                .collect(Collectors.toMap(r -> ((Number) r[0]).longValue(), r -> ((Number) r[1]).longValue()));
        return list.stream().map(q -> toDto(q, counts.getOrDefault(q.getId(), 0L))).toList();
    }

    private static QuizDto toDto(Quiz q, long count) {
        return new QuizDto(q.getId(), q.getCourseId(), q.getTeacherId(), q.getTitle(), q.getStatus(), count);
    }
}
