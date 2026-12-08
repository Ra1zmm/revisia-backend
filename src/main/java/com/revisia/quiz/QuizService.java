package com.revisia.quiz;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.revisia.ai.LlmClient.LlmQuestion;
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
 * Quiz lifecycle: EN_GENERATION -> BROUILLON (or ECHEC) -> PUBLIE.
 * Principle: the AI proposes, the teacher decides. Only {@link #publish} moves a quiz to PUBLIE.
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

    // ------------------------------------------------------------------ DTOs

    public record QuizDto(Long id, Long courseId, Long teacherId, String title, String status, long questionCount) {}

    /** correctOption and explanation are null (so absent from the JSON) for a student. */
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
            @NotBlank @Pattern(regexp = "[ABCDabcd]", message = "must be A, B, C or D") String correctOption,
            @Size(max = 2000) String explanation) {}

    /** Data read inside the transaction and handed to the asynchronous job. */
    public record PendingGeneration(Long quizId, Long teacherId, String quizTitle, String courseTitle,
                                    String courseContent, String difficulty, int questionCount) {}

    // ------------------------------------------------------------------ generation

    @Transactional
    public PendingGeneration createPending(Long teacherId, Long courseId, String title, int questionCount) {
        Course course = courses.findById(courseId).orElseThrow(() -> ApiException.notFound("Course not found"));
        if (!course.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("This course belongs to another teacher");
        }
        if (course.getContent() == null || course.getContent().isBlank()) {
            throw ApiException.badRequest("The course has no usable text");
        }
        String quizTitle = (title == null || title.isBlank()) ? "Quiz - " + course.getTitle() : title.trim();
        if (quizTitle.length() > 255) {
            quizTitle = quizTitle.substring(0, 255);
        }
        Quiz quiz = quizzes.save(new Quiz(course, users.getReferenceById(teacherId), quizTitle));
        log.info("Quiz {} created as EN_GENERATION for course {}", quiz.getId(), courseId);
        return new PendingGeneration(quiz.getId(), teacherId, quizTitle, course.getTitle(), course.getContent(),
                course.getDifficulty(), questionCount);
    }

    /** Saves the generated questions and moves the quiz to BROUILLON (never to PUBLIE). */
    @Transactional
    public void saveGenerated(Long quizId, List<LlmQuestion> generated) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz not found"));
        if (!Quiz.EN_GENERATION.equals(quiz.getStatus())) {
            log.warn("Quiz {} is no longer EN_GENERATION ({}), result ignored", quizId, quiz.getStatus());
            return;
        }
        for (LlmQuestion g : generated) {
            questions.save(new Question(quiz, g.text(), g.optionA(), g.optionB(), g.optionC(), g.optionD(),
                    g.correctOption(), g.explanation()));
        }
        quiz.setStatus(Quiz.BROUILLON);
        notifications.notify(quiz.getTeacherId(), quizId, "The quiz \"" + quiz.getTitle() + "\" has been generated ("
                + generated.size() + " questions). Review it, then publish it.");
        log.info("Quiz {}: {} questions saved, status BROUILLON", quizId, generated.size());
    }

    @Transactional
    public void markFailed(Long quizId, String reason, String status) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz not found"));
        quiz.setStatus(status);
        notifications.notify(quiz.getTeacherId(), quizId,
                "Generation of the quiz \"" + quiz.getTitle() + "\" failed: " + reason);
        log.warn("Quiz {}: generation failed ({}), status {}", quizId, reason, status);
    }

    /** At startup no generation can be running: release quizzes left stuck. */
    @Transactional
    public int failStuckGenerations() {
        return quizzes.updateStatus(Quiz.EN_GENERATION, Quiz.ECHEC);
    }

    // ------------------------------------------------------------------ teacher

    @Transactional
    public QuizDto publish(Long quizId, Long teacherId) {
        Quiz quiz = ownedQuiz(quizId, teacherId);
        if (!Quiz.BROUILLON.equals(quiz.getStatus())) {
            throw ApiException.conflict("Only a BROUILLON quiz can be published (current status: " + quiz.getStatus() + ")");
        }
        long count = questions.countByQuiz_Id(quizId);
        if (count == 0) {
            throw ApiException.conflict("Cannot publish a quiz without questions");
        }
        quiz.setStatus(Quiz.PUBLIE);
        log.info("Quiz {} published by teacher {}", quizId, teacherId);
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

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public List<QuizDto> published() {
        return toDtos(quizzes.findByStatusOrderByIdDesc(Quiz.PUBLIE));
    }

    /** Owning teacher: questions + answers. Student: published quiz only, without answers. */
    @Transactional(readOnly = true)
    public List<QuestionDto> questions(Long quizId, AuthUser user) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz not found"));
        boolean owner = user.isTeacher() && quiz.getTeacherId().equals(user.id());
        if (!owner && !(user.isStudent() && quiz.isPublished())) {
            throw ApiException.forbidden("You do not have access to this quiz");
        }
        return questions.findByQuiz_IdOrderByIdAsc(quizId).stream().map(q -> QuestionDto.of(q, owner)).toList();
    }

    // ------------------------------------------------------------------ helpers

    private Quiz ownedQuiz(Long quizId, Long teacherId) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz not found"));
        if (!quiz.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("This quiz belongs to another teacher");
        }
        return quiz;
    }

    /** Editing is only allowed in BROUILLON: a published quiz may already have attempts. */
    private Question editableQuestion(Long questionId, Long teacherId) {
        Question q = questions.findById(questionId).orElseThrow(() -> ApiException.notFound("Question not found"));
        Quiz quiz = q.getQuiz();
        if (!quiz.getTeacherId().equals(teacherId)) {
            throw ApiException.forbidden("This question belongs to another teacher's quiz");
        }
        if (!Quiz.BROUILLON.equals(quiz.getStatus())) {
            throw ApiException.conflict("Only questions of a BROUILLON quiz can be edited (status: " + quiz.getStatus() + ")");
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
