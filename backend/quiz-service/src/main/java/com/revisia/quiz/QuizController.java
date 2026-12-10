package com.revisia.quiz;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.revisia.auth.AuthUser;
import com.revisia.common.ApiException;
import com.revisia.quiz.QuizService.PendingGeneration;
import com.revisia.quiz.QuizService.QuestionDto;
import com.revisia.quiz.QuizService.QuestionUpdateRequest;
import com.revisia.quiz.QuizService.QuizDto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/quizzes")
public class QuizController {

    private final QuizService service;
    private final QuizGenerationWorker worker;

    public QuizController(QuizService service, QuizGenerationWorker worker) {
        this.service = service;
        this.worker = worker;
    }

    public record GenerateRequest(@NotNull Long courseId,
                                  @Size(max = 255) String title,
                                  @Min(1) @Max(20) Integer questionCount) {}

    /** 202 Accepted : le quiz est créé EN_GENERATION, l'IA travaille en arrière-plan. */
    @PostMapping("/generate")
    public ResponseEntity<Map<String, Object>> generate(@Valid @RequestBody GenerateRequest req) {
        int count = req.questionCount() == null ? 5 : req.questionCount();
        // transaction validée avant le lancement asynchrone : le worker voit toujours le quiz
        PendingGeneration job = service.createPending(AuthUser.current().id(), req.courseId(), req.title(), count);
        worker.generate(job);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Map.of("quizId", job.quizId(), "status", Quiz.EN_GENERATION));
    }

    @PutMapping("/{id}/publish")
    public QuizDto publish(@PathVariable Long id) {
        return service.publish(id, AuthUser.current().id());
    }

    @GetMapping("/published")
    public List<QuizDto> published() {
        return service.published();
    }

    @GetMapping("/teacher/{id}")
    public List<QuizDto> byTeacher(@PathVariable Long id) {
        if (!id.equals(AuthUser.current().id())) {
            throw ApiException.forbidden("Vous ne pouvez consulter que vos propres quiz");
        }
        return service.byTeacher(id);
    }

    @GetMapping("/{id}/questions")
    public List<QuestionDto> questions(@PathVariable Long id) {
        return service.questions(id, AuthUser.current());
    }

    @PutMapping("/questions/{id}")
    public QuestionDto updateQuestion(@PathVariable Long id, @Valid @RequestBody QuestionUpdateRequest req) {
        return service.updateQuestion(id, AuthUser.current().id(), req);
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<Void> deleteQuestion(@PathVariable Long id) {
        service.deleteQuestion(id, AuthUser.current().id());
        return ResponseEntity.noContent().build();
    }
}
