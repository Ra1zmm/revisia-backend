package com.revisia.ai;

import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.revisia.ai.grpc.AiServiceGrpc;
import com.revisia.ai.grpc.ExplainRequest;
import com.revisia.ai.grpc.ExplainResponse;
import com.revisia.attempt.AttemptAnswerRepository;
import com.revisia.auth.AuthUser;
import com.revisia.common.ApiException;
import com.revisia.quiz.Question;
import com.revisia.quiz.QuestionRepository;
import com.revisia.quiz.Quiz;

import io.grpc.Context;
import io.grpc.StatusRuntimeException;
import net.devh.boot.grpc.client.inject.GrpcClient;

/**
 * GET /explain/{questionId}?studentAnswer=X : explication IA diffusée en Server-Sent Events.
 * Événements : "chunk" (morceau de texte), "done" (fin), "error" (message d'erreur).
 */
@RestController
public class ExplainController {

    private static final Logger log = LoggerFactory.getLogger(ExplainController.class);
    private static final long SSE_TIMEOUT_MS = 180_000;

    @GrpcClient("ai")
    private AiServiceGrpc.AiServiceBlockingStub aiStub;

    private final QuestionRepository questions;
    private final AttemptAnswerRepository answers;
    private final TaskExecutor executor;

    public ExplainController(QuestionRepository questions, AttemptAnswerRepository answers,
                             @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
        this.questions = questions;
        this.answers = answers;
        this.executor = executor;
    }

    @GetMapping(value = "/explain/{questionId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Transactional(readOnly = true)
    public SseEmitter explain(@PathVariable Long questionId, @RequestParam String studentAnswer) {
        String answer = studentAnswer.trim().toUpperCase();
        if (!answer.matches("[ABCD]")) {
            throw ApiException.badRequest("studentAnswer doit être A, B, C ou D");
        }
        Question q = questions.findById(questionId).orElseThrow(() -> ApiException.notFound("Question introuvable"));
        checkAccess(q, AuthUser.current());

        ExplainRequest request = ExplainRequest.newBuilder()
                .setQuestionText(q.getText())
                .setOptionA(q.getOptionA()).setOptionB(q.getOptionB())
                .setOptionC(q.getOptionC()).setOptionD(q.getOptionD())
                .setCorrectOption(q.getCorrectOption())
                .setStudentAnswer(answer)
                .setReferenceExplanation(q.getExplanation() == null ? "" : q.getExplanation())
                .build();

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        // annule l'appel gRPC (et donc Ollama) si le client se déconnecte ou si le délai expire
        Context.CancellableContext grpcContext = Context.current().withCancellation();
        emitter.onCompletion(() -> grpcContext.cancel(null));
        emitter.onTimeout(() -> {
            grpcContext.cancel(null);
            emitter.complete();
        });
        emitter.onError(e -> grpcContext.cancel(null));

        executor.execute(() -> grpcContext.run(() -> stream(request, emitter, questionId)));
        return emitter;
    }

    private void stream(ExplainRequest request, SseEmitter emitter, Long questionId) {
        try {
            Iterator<ExplainResponse> it = aiStub.withDeadlineAfter(SSE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .explainQuestion(request);
            while (it.hasNext()) {
                ExplainResponse part = it.next();
                if (!part.getChunk().isEmpty()) {
                    emitter.send(SseEmitter.event().name("chunk").data(part.getChunk()));
                }
            }
            emitter.send(SseEmitter.event().name("done").data("[FIN]"));
            emitter.complete();
        } catch (StatusRuntimeException e) {
            String msg = e.getStatus().getDescription() != null ? e.getStatus().getDescription() : e.getStatus().getCode().name();
            log.warn("Explication de la question {} impossible : {}", questionId, msg);
            sendErrorAndClose(emitter, "Explication indisponible : " + msg);
        } catch (IOException | IllegalStateException e) {
            log.debug("Client SSE déconnecté pendant l'explication de la question {}", questionId);
        }
    }

    private static void sendErrorAndClose(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().name("error").data(message));
            emitter.complete();
        } catch (IOException | IllegalStateException ignored) {
            // client déjà parti
        }
    }

    /**
     * L'explication révèle la bonne réponse : un étudiant n'y a accès qu'après avoir soumis
     * une réponse à cette question ; un enseignant seulement pour ses propres quiz.
     */
    private void checkAccess(Question q, AuthUser user) {
        Quiz quiz = q.getQuiz();
        if (user.isTeacher()) {
            if (!quiz.getTeacherId().equals(user.id())) {
                throw ApiException.forbidden("Cette question appartient au quiz d'un autre enseignant");
            }
        } else if (!quiz.isPublished() || !answers.studentAnswered(user.id(), q.getId())) {
            throw ApiException.forbidden("Soumettez d'abord vos réponses à ce quiz pour obtenir l'explication");
        }
    }
}
