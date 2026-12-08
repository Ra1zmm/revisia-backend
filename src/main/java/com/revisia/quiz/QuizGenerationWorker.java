package com.revisia.quiz;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.revisia.ai.LlmClient.LlmQuestion;
import com.revisia.ai.grpc.AiServiceGrpc;
import com.revisia.ai.grpc.GenerateQuizRequest;
import com.revisia.ai.grpc.GenerateQuizResponse;

import io.grpc.StatusRuntimeException;
import net.devh.boot.grpc.client.inject.GrpcClient;

/** Asynchronous job (@Async): calls gRPC GenerateQuiz, then saves the result. */
@Component
public class QuizGenerationWorker {

    private static final Logger log = LoggerFactory.getLogger(QuizGenerationWorker.class);

    @GrpcClient("ai")
    private AiServiceGrpc.AiServiceBlockingStub aiStub;

    private final QuizService quizService;
    private final long deadlineSeconds;

    public QuizGenerationWorker(QuizService quizService,
                                @Value("${revisia.ollama.timeout-seconds}") long ollamaTimeoutSeconds) {
        this.quizService = quizService;
        // the gRPC call must never wait forever
        this.deadlineSeconds = ollamaTimeoutSeconds + 30;
    }

    @Async
    public void generate(QuizService.PendingGeneration job) {
        log.info("Async generation of quiz {} started", job.quizId());
        try {
            GenerateQuizResponse response = aiStub.withDeadlineAfter(deadlineSeconds, TimeUnit.SECONDS)
                    .generateQuiz(GenerateQuizRequest.newBuilder()
                            .setCourseTitle(job.courseTitle())
                            .setCourseContent(job.courseContent())
                            .setQuestionCount(job.questionCount())
                            .setDifficulty(job.difficulty() == null ? "" : job.difficulty())
                            .build());
            List<LlmQuestion> generated = response.getQuestionsList().stream()
                    .map(g -> new LlmQuestion(g.getText(), g.getOptionA(), g.getOptionB(), g.getOptionC(),
                            g.getOptionD(), g.getCorrectOption(), g.getExplanation()))
                    .toList();
            if (generated.isEmpty()) {
                fail(job.quizId(), "the AI service returned no questions");
                return;
            }
            quizService.saveGenerated(job.quizId(), generated);
        } catch (StatusRuntimeException e) {
            String reason = e.getStatus().getDescription() != null ? e.getStatus().getDescription() : e.getStatus().getCode().name();
            fail(job.quizId(), reason);
        } catch (RuntimeException e) {
            log.error("Generation of quiz {}: unexpected error", job.quizId(), e);
            fail(job.quizId(), "internal error while saving");
        }
    }

    /** Never leaves a quiz stuck in EN_GENERATION. */
    private void fail(Long quizId, String reason) {
        try {
            quizService.markFailed(quizId, reason, Quiz.ECHEC);
        } catch (DataAccessException e) {
            // if a database CHECK constraint rejects ECHEC, the quiz goes back to an empty BROUILLON (not publishable)
            log.warn("Status ECHEC rejected by the database ({}), falling back to BROUILLON", e.getMostSpecificCause().getMessage());
            quizService.markFailed(quizId, reason, Quiz.BROUILLON);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void releaseStuckQuizzes() {
        try {
            int n = quizService.failStuckGenerations();
            if (n > 0) {
                log.warn("{} quiz(zes) stuck in EN_GENERATION set to ECHEC at startup", n);
            }
        } catch (DataAccessException e) {
            log.warn("Could not release stuck quizzes: {}", e.getMostSpecificCause().getMessage());
        }
    }
}
