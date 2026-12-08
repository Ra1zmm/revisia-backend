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

/** gRPC AiService implementation (port 9090), backed by Ollama. */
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
                    .withDescription("Empty course content or invalid question count").asRuntimeException());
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
            log.warn("GenerateQuiz failed: {}", e.getMessage());
            responseObserver.onError(Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (RuntimeException e) {
            log.error("GenerateQuiz: unexpected error", e);
            responseObserver.onError(Status.INTERNAL.withDescription("Internal AI service error").asRuntimeException());
        }
    }

    @Override
    public void explainQuestion(ExplainRequest request, StreamObserver<ExplainResponse> responseObserver) {
        ServerCallStreamObserver<ExplainResponse> observer = (ServerCallStreamObserver<ExplainResponse>) responseObserver;
        try {
            llm.streamExplanation(buildExplainPrompt(request), chunk -> {
                if (observer.isCancelled()) {
                    throw new CancellationException("client gone");
                }
                observer.onNext(ExplainResponse.newBuilder().setChunk(chunk).build());
            });
            observer.onNext(ExplainResponse.newBuilder().setDone(true).build());
            observer.onCompleted();
        } catch (CancellationException e) {
            log.debug("ExplainQuestion cancelled by the client");
        } catch (LlmException e) {
            log.warn("ExplainQuestion failed: {}", e.getMessage());
            observer.onError(Status.UNAVAILABLE.withDescription(e.getMessage()).asRuntimeException());
        } catch (RuntimeException e) {
            log.error("ExplainQuestion: unexpected error", e);
            observer.onError(Status.INTERNAL.withDescription("Internal AI service error").asRuntimeException());
        }
    }

    static String buildExplainPrompt(ExplainRequest r) {
        boolean correct = r.getStudentAnswer().equalsIgnoreCase(r.getCorrectOption());
        return """
                You are a kind teacher. In English, simply and in at most 150 words, explain \
                to a student %s.

                Question: %s
                A) %s
                B) %s
                C) %s
                D) %s

                Correct answer: %s
                Student's answer: %s
                Reference explanation: %s

                %s End with a short tip to remember the concept. Do not use Markdown.
                """.formatted(
                correct ? "why their answer is right" : "why their answer is wrong and what the correct answer is",
                r.getQuestionText(), r.getOptionA(), r.getOptionB(), r.getOptionC(), r.getOptionD(),
                r.getCorrectOption(), r.getStudentAnswer(),
                r.getReferenceExplanation().isBlank() ? "(none)" : r.getReferenceExplanation(),
                correct ? "Confirm the reasoning." : "Explain the student's likely mistake, then the correct answer.");
    }
}
