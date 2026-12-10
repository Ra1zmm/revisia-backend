package com.revisia.ai;

import java.util.concurrent.CancellationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.revisia.ai.LlmClient.LlmException;
import com.revisia.ai.LlmClient.LlmQuestion;
import com.revisia.ai.grpc.AiServiceGrpc;
import com.revisia.ai.grpc.ExplainRequest;
import com.revisia.ai.grpc.ExplainResponse;
import com.revisia.ai.grpc.GenerateQuizRequest;
import com.revisia.ai.grpc.GenerateQuizResponse;
import com.revisia.ai.grpc.GeneratedQuestion;

import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;

/** Implémentation du service gRPC AiService (port 9090), adossée à Ollama. */
@GrpcService
public class AiGrpcService extends AiServiceGrpc.AiServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(AiGrpcService.class);

    private final LlmClient llm;

    public AiGrpcService(LlmClient llm) {
        this.llm = llm;
    }

    @Override
    public void generateQuiz(GenerateQuizRequest request, StreamObserver<GenerateQuizResponse> responseObserver) {
        if (request.getCourseContent().isBlank() || request.getQuestionCount() < 1) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Contenu du cours vide ou nombre de questions invalide").asRuntimeException());
            return;
        }
        try {
            GenerateQuizResponse.Builder response = GenerateQuizResponse.newBuilder();
            for (LlmQuestion q : llm.generateQuiz(request.getCourseTitle(), request.getCourseContent(),
                    request.getQuestionCount(), request.getDifficulty())) {
                response.addQuestions(GeneratedQuestion.newBuilder()
                        .setText(q.text())
                        .setOptionA(q.optionA()).setOptionB(q.optionB())
                        .setOptionC(q.optionC()).setOptionD(q.optionD())
                        .setCorrectOption(q.correctOption())
                        .setExplanation(q.explanation()));
            }
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        } catch (LlmException e) {
            log.warn("GenerateQuiz en échec : {}", e.getMessage());
            responseObserver.onError(Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (RuntimeException e) {
            log.error("GenerateQuiz : erreur inattendue", e);
            responseObserver.onError(Status.INTERNAL.withDescription("Erreur interne du service IA").asRuntimeException());
        }
    }

    @Override
    public void explainQuestion(ExplainRequest request, StreamObserver<ExplainResponse> responseObserver) {
        ServerCallStreamObserver<ExplainResponse> observer = (ServerCallStreamObserver<ExplainResponse>) responseObserver;
        try {
            llm.streamExplanation(buildExplainPrompt(request), chunk -> {
                if (observer.isCancelled()) {
                    throw new CancellationException("client parti");
                }
                observer.onNext(ExplainResponse.newBuilder().setChunk(chunk).build());
            });
            observer.onNext(ExplainResponse.newBuilder().setDone(true).build());
            observer.onCompleted();
        } catch (CancellationException e) {
            log.debug("ExplainQuestion annulé par le client");
        } catch (LlmException e) {
            log.warn("ExplainQuestion en échec : {}", e.getMessage());
            observer.onError(Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (RuntimeException e) {
            log.error("ExplainQuestion : erreur inattendue", e);
            observer.onError(Status.INTERNAL.withDescription("Erreur interne du service IA").asRuntimeException());
        }
    }

    static String buildExplainPrompt(ExplainRequest r) {
        boolean correct = r.getStudentAnswer().equalsIgnoreCase(r.getCorrectOption());
        return """
                Tu es un professeur bienveillant. Explique en français, simplement et en 150 mots maximum, \
                à un étudiant %s.

                Question : %s
                A) %s
                B) %s
                C) %s
                D) %s

                Bonne réponse : %s
                Réponse de l'étudiant : %s
                Explication de référence : %s

                %s Termine par une astuce courte pour retenir la notion. N'utilise pas de Markdown.
                """.formatted(
                correct ? "pourquoi sa réponse est juste" : "pourquoi sa réponse est fausse et quelle est la bonne réponse",
                r.getQuestionText(), r.getOptionA(), r.getOptionB(), r.getOptionC(), r.getOptionD(),
                r.getCorrectOption(), r.getStudentAnswer(),
                r.getReferenceExplanation().isBlank() ? "(aucune)" : r.getReferenceExplanation(),
                correct ? "Confirme le raisonnement." : "Explique l'erreur probable de l'étudiant, puis la bonne réponse.");
    }
}
