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

import com.revisia.ai.grpc.AiServiceGrpc;
import com.revisia.ai.grpc.GenerateQuizRequest;
import com.revisia.ai.grpc.GenerateQuizResponse;

import io.grpc.StatusRuntimeException;
import net.devh.boot.grpc.client.inject.GrpcClient;

/** Traitement asynchrone (@Async) : appelle gRPC GenerateQuiz puis enregistre le résultat. */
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
        // l'appel gRPC ne doit jamais attendre indéfiniment
        this.deadlineSeconds = ollamaTimeoutSeconds + 30;
    }

    @Async
    public void generate(QuizService.PendingGeneration job) {
        log.info("Génération asynchrone du quiz {} démarrée", job.quizId());
        try {
            GenerateQuizResponse response = aiStub.withDeadlineAfter(deadlineSeconds, TimeUnit.SECONDS)
                    .generateQuiz(GenerateQuizRequest.newBuilder()
                            .setCourseTitle(job.courseTitle())
                            .setCourseContent(job.courseContent())
                            .setQuestionCount(job.questionCount())
                            .setDifficulty(job.difficulty() == null ? "" : job.difficulty())
                            .build());
            List<QuestionDraft> generated = response.getQuestionsList().stream()
                    .map(g -> new QuestionDraft(g.getText(), g.getOptionA(), g.getOptionB(), g.getOptionC(),
                            g.getOptionD(), g.getCorrectOption(), g.getExplanation()))
                    .toList();
            if (generated.isEmpty()) {
                fail(job.quizId(), "le service IA n'a renvoyé aucune question");
                return;
            }
            quizService.saveGenerated(job.quizId(), generated);
        } catch (StatusRuntimeException e) {
            String reason = e.getStatus().getDescription() != null ? e.getStatus().getDescription() : e.getStatus().getCode().name();
            fail(job.quizId(), reason);
        } catch (RuntimeException e) {
            log.error("Génération du quiz {} : erreur inattendue", job.quizId(), e);
            fail(job.quizId(), "erreur interne lors de l'enregistrement");
        }
    }

    /** Ne laisse jamais un quiz bloqué en EN_GENERATION. */
    private void fail(Long quizId, String reason) {
        try {
            quizService.markFailed(quizId, reason, Quiz.ECHEC);
        } catch (DataAccessException e) {
            // si une contrainte CHECK de la base refuse ECHEC, le quiz revient en BROUILLON vide (non publiable)
            log.warn("Statut ECHEC refusé par la base ({}), repli sur BROUILLON", e.getMostSpecificCause().getMessage());
            quizService.markFailed(quizId, reason, Quiz.BROUILLON);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void releaseStuckQuizzes() {
        try {
            int n = quizService.failStuckGenerations();
            if (n > 0) {
                log.warn("{} quiz bloqué(s) en EN_GENERATION passé(s) en ECHEC au démarrage", n);
            }
        } catch (DataAccessException e) {
            log.warn("Impossible de libérer les quiz bloqués : {}", e.getMostSpecificCause().getMessage());
        }
    }
}
