package com.revisia.ai;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * HTTP client for Ollama (POST /api/generate). Never makes up questions:
 * on error or unusable output it throws {@link LlmException}.
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    static final int MAX_TEXT = 1000;
    static final int MAX_OPTION = 255;
    static final int MAX_EXPLANATION = 2000;

    /** A validated question produced by the model. */
    public record LlmQuestion(String text, String optionA, String optionB, String optionC, String optionD,
                              String correctOption, String explanation) {}

    public static class LlmException extends RuntimeException {
        public LlmException(String message) {
            super(message);
        }

        public LlmException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String baseUrl;
    private final String model;
    private final Duration timeout;
    private final int maxCourseChars;

    public LlmClient(ObjectMapper mapper,
                     @Value("${revisia.ollama.url}") String baseUrl,
                     @Value("${revisia.ollama.model}") String model,
                     @Value("${revisia.ollama.timeout-seconds}") long timeoutSeconds,
                     @Value("${revisia.ollama.max-course-chars}") int maxCourseChars) {
        this.mapper = mapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.maxCourseChars = maxCourseChars;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    // ------------------------------------------------------------------ quiz generation

    public List<LlmQuestion> generateQuiz(String courseTitle, String courseContent, int count, String difficulty) {
        // shortcut: the course is truncated to max-course-chars (mistral's limited context); split into chunks if courses get long
        String content = courseContent.length() > maxCourseChars ? courseContent.substring(0, maxCourseChars) : courseContent;
        String prompt = """
                You are a teacher writing a multiple-choice quiz in English from a course.
                Course: "%s" (difficulty level: %s)

                COURSE CONTENT:
                \"\"\"
                %s
                \"\"\"

                Write exactly %d multiple-choice questions based only on this content.
                Rules:
                - each question has 4 different options (A, B, C, D) and ONLY ONE correct answer;
                - "correct" contains only the letter of the correct answer;
                - "explanation" briefly explains why it is the correct answer.
                Reply ONLY with valid JSON of the form:
                {"questions":[{"question":"...","options":{"A":"...","B":"...","C":"...","D":"..."},"correct":"A","explanation":"..."}]}
                """.formatted(courseTitle, difficulty == null ? "MEDIUM" : difficulty, content, count);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("prompt", prompt);
        body.put("stream", false);
        body.put("format", "json");
        body.put("options", Map.of("temperature", 0.3, "num_ctx", 8192));

        log.info("Calling Ollama ({}): generating {} questions for \"{}\"", model, count, courseTitle);
        HttpResponse<String> response = send(body, HttpResponse.BodyHandlers.ofString());
        checkStatus(response.statusCode(), response.body());
        try {
            String raw = mapper.readTree(response.body()).path("response").asText("");
            List<LlmQuestion> questions = parseQuestions(mapper, raw, count);
            log.info("Ollama produced {} valid question(s)", questions.size());
            return questions;
        } catch (JsonProcessingException e) {
            throw new LlmException("Unreadable Ollama response", e);
        }
    }

    /**
     * Parses and validates the JSON produced by the model. Incomplete questions are skipped;
     * if none is valid, throws {@link LlmException}.
     */
    static List<LlmQuestion> parseQuestions(ObjectMapper mapper, String raw, int max) {
        JsonNode root;
        try {
            root = mapper.readTree(extractJson(raw));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new LlmException("The model did not return valid JSON");
        }
        JsonNode array = root.isArray() ? root : root.path("questions");
        if (!array.isArray() || array.isEmpty()) {
            throw new LlmException("The model's JSON contains no questions");
        }
        List<LlmQuestion> valid = new ArrayList<>();
        int rejected = 0;
        for (JsonNode node : array) {
            LlmQuestion q = toQuestion(node);
            if (q == null) {
                rejected++;
            } else if (valid.size() < max) {
                valid.add(q);
            }
        }
        if (rejected > 0) {
            log.warn("{} incomplete or invalid question(s) skipped", rejected);
        }
        if (valid.isEmpty()) {
            throw new LlmException("No valid question in the model's response");
        }
        return valid;
    }

    private static String extractJson(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("empty");
        }
        int start = raw.indexOf('{');
        int startArr = raw.indexOf('[');
        if (start < 0 || (startArr >= 0 && startArr < start)) {
            start = startArr;
        }
        int end = Math.max(raw.lastIndexOf('}'), raw.lastIndexOf(']'));
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("no JSON");
        }
        return raw.substring(start, end + 1);
    }

    private static LlmQuestion toQuestion(JsonNode node) {
        String text = firstText(node, "question", "text", "enonce");
        List<String> options = new ArrayList<>();
        JsonNode opts = node.path("options");
        if (opts.isObject()) {
            for (String letter : List.of("A", "B", "C", "D")) {
                JsonNode o = opts.has(letter) ? opts.get(letter) : opts.path(letter.toLowerCase(Locale.ROOT));
                options.add(clean(o.asText(null)));
            }
        } else if (opts.isArray()) {
            for (Iterator<JsonNode> it = opts.elements(); it.hasNext(); ) {
                options.add(clean(it.next().asText(null)));
            }
        } else {
            for (String key : List.of("option_a", "option_b", "option_c", "option_d")) {
                options.add(clean(node.path(key).asText(null)));
            }
        }
        String correct = firstText(node, "correct", "correct_option", "answer", "reponse");
        String explanation = firstText(node, "explanation", "explication");

        if (isBlank(text) || options.size() != 4 || options.stream().anyMatch(LlmClient::isBlank)
                || isBlank(explanation)) {
            return null;
        }
        Set<String> distinct = new HashSet<>();
        options.forEach(o -> distinct.add(o.toLowerCase(Locale.ROOT)));
        if (distinct.size() != 4) {
            return null; // duplicate options: ambiguous question
        }
        String letter = toLetter(correct, options);
        if (letter == null || text.length() > MAX_TEXT || explanation.length() > MAX_EXPLANATION
                || options.stream().anyMatch(o -> o.length() > MAX_OPTION)) {
            return null;
        }
        return new LlmQuestion(text.trim(), options.get(0), options.get(1), options.get(2), options.get(3),
                letter, explanation.trim());
    }

    private static String toLetter(String correct, List<String> options) {
        if (isBlank(correct)) {
            return null;
        }
        String c = correct.trim();
        if (c.length() <= 3) {
            char first = Character.toUpperCase(c.charAt(0));
            if (first >= 'A' && first <= 'D') {
                return String.valueOf(first);
            }
        }
        // the model sometimes copies the text of the correct option
        String cleaned = clean(c);
        for (int i = 0; i < 4; i++) {
            if (options.get(i).equalsIgnoreCase(cleaned)) {
                return String.valueOf((char) ('A' + i));
            }
        }
        return null;
    }

    /** Strips an "A) " / "b. " prefix the model may add. */
    private static String clean(String option) {
        if (option == null) {
            return null;
        }
        return option.trim().replaceFirst("^[A-Da-d]\\s*[).:\\-]\\s+", "").trim();
    }

    private static String firstText(JsonNode node, String... keys) {
        for (String k : keys) {
            JsonNode v = node.get(k);
            if (v != null && !v.isNull() && !v.asText().isBlank()) {
                return v.asText();
            }
        }
        return null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    // ------------------------------------------------------------------ streamed explanation

    /** Sends each generated chunk to {@code onChunk} as it arrives (Ollama NDJSON response). */
    public void streamExplanation(String prompt, Consumer<String> onChunk) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("prompt", prompt);
        body.put("stream", true);
        body.put("options", Map.of("temperature", 0.4));

        HttpResponse<Stream<String>> response = send(body, HttpResponse.BodyHandlers.ofLines());
        if (response.statusCode() != 200) {
            try (Stream<String> errLines = response.body()) {
                checkStatus(response.statusCode(), String.join("\n", errLines.limit(5).toList()));
            }
        }
        try (Stream<String> lines = response.body()) {
            Iterator<String> it = lines.iterator();
            while (it.hasNext()) {
                String line = it.next();
                if (line.isBlank()) {
                    continue;
                }
                JsonNode node = mapper.readTree(line);
                if (node.hasNonNull("error")) {
                    throw new LlmException("Ollama error: " + node.get("error").asText());
                }
                String chunk = node.path("response").asText("");
                if (!chunk.isEmpty()) {
                    onChunk.accept(chunk);
                }
                if (node.path("done").asBoolean(false)) {
                    break;
                }
            }
        } catch (JsonProcessingException e) {
            throw new LlmException("Unreadable Ollama stream", e);
        }
    }

    // ------------------------------------------------------------------ HTTP

    private <T> HttpResponse<T> send(Map<String, Object> body, HttpResponse.BodyHandler<T> handler) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/generate"))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            return http.send(request, handler);
        } catch (ConnectException e) {
            throw new LlmException("Ollama unreachable at " + baseUrl + " (run \"ollama serve\")", e);
        } catch (HttpTimeoutException e) {
            throw new LlmException("Ollama did not answer within " + timeout.toSeconds() + " s", e);
        } catch (IOException e) {
            throw new LlmException("Communication error with Ollama: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Ollama call interrupted", e);
        }
    }

    private void checkStatus(int status, String body) {
        if (status == 200) {
            return;
        }
        if (status == 404) {
            throw new LlmException("Model \"" + model + "\" not found in Ollama (run \"ollama pull " + model + "\")");
        }
        throw new LlmException("Ollama answered HTTP " + status + ": " + body);
    }
}
