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
 * Client HTTP pour Ollama (POST /api/generate). Ne fabrique jamais de questions :
 * en cas d'erreur ou de réponse inexploitable, lève {@link LlmException}.
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    static final int MAX_TEXT = 1000;
    static final int MAX_OPTION = 255;
    static final int MAX_EXPLANATION = 2000;

    /** Question validée issue du modèle. */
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

    // ------------------------------------------------------------------ génération de QCM

    public List<LlmQuestion> generateQuiz(String courseTitle, String courseContent, int count, String difficulty) {
        // shortcut: le cours est tronqué à max-course-chars (contexte limité de mistral) ; découper en morceaux si les cours sont longs
        String content = courseContent.length() > maxCourseChars ? courseContent.substring(0, maxCourseChars) : courseContent;
        String prompt = """
                Tu es un enseignant qui rédige un QCM en français à partir d'un cours.
                Cours : "%s" (niveau de difficulté : %s)

                CONTENU DU COURS :
                \"\"\"
                %s
                \"\"\"

                Rédige exactement %d questions à choix multiples portant uniquement sur ce contenu.
                Règles :
                - chaque question a 4 propositions différentes (A, B, C, D) et UNE SEULE bonne réponse ;
                - "correct" contient uniquement la lettre de la bonne réponse ;
                - "explanation" explique brièvement pourquoi c'est la bonne réponse.
                Réponds UNIQUEMENT avec du JSON valide de la forme :
                {"questions":[{"question":"...","options":{"A":"...","B":"...","C":"...","D":"..."},"correct":"A","explanation":"..."}]}
                """.formatted(courseTitle, difficulty == null ? "MOYEN" : difficulty, content, count);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("prompt", prompt);
        body.put("stream", false);
        body.put("format", "json");
        body.put("options", Map.of("temperature", 0.3, "num_ctx", 8192));

        log.info("Appel Ollama ({}) : génération de {} questions pour « {} »", model, count, courseTitle);
        HttpResponse<String> response = send(body, HttpResponse.BodyHandlers.ofString());
        checkStatus(response.statusCode(), response.body());
        try {
            String raw = mapper.readTree(response.body()).path("response").asText("");
            List<LlmQuestion> questions = parseQuestions(mapper, raw, count);
            log.info("Ollama a produit {} question(s) valide(s)", questions.size());
            return questions;
        } catch (JsonProcessingException e) {
            throw new LlmException("Réponse Ollama illisible", e);
        }
    }

    /**
     * Parse et valide le JSON produit par le modèle. Les questions incomplètes sont ignorées ;
     * si aucune n'est valide, lève {@link LlmException}.
     */
    static List<LlmQuestion> parseQuestions(ObjectMapper mapper, String raw, int max) {
        JsonNode root;
        try {
            root = mapper.readTree(extractJson(raw));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new LlmException("Le modèle n'a pas renvoyé de JSON valide");
        }
        JsonNode array = root.isArray() ? root : root.path("questions");
        if (!array.isArray() || array.isEmpty()) {
            throw new LlmException("Le JSON du modèle ne contient aucune question");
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
            log.warn("{} question(s) incomplète(s) ou invalide(s) ignorée(s)", rejected);
        }
        if (valid.isEmpty()) {
            throw new LlmException("Aucune question valide dans la réponse du modèle");
        }
        return valid;
    }

    private static String extractJson(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("vide");
        }
        int start = raw.indexOf('{');
        int startArr = raw.indexOf('[');
        if (start < 0 || (startArr >= 0 && startArr < start)) {
            start = startArr;
        }
        int end = Math.max(raw.lastIndexOf('}'), raw.lastIndexOf(']'));
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("pas de JSON");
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
            return null; // propositions en double : question ambiguë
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
        // le modèle a parfois recopié le texte de la bonne proposition
        String cleaned = clean(c);
        for (int i = 0; i < 4; i++) {
            if (options.get(i).equalsIgnoreCase(cleaned)) {
                return String.valueOf((char) ('A' + i));
            }
        }
        return null;
    }

    /** Retire un préfixe "A) " / "b. " éventuellement ajouté par le modèle. */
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

    // ------------------------------------------------------------------ explication en streaming

    /** Envoie chaque morceau généré à {@code onChunk} au fur et à mesure (réponse NDJSON d'Ollama). */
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
                    throw new LlmException("Erreur Ollama : " + node.get("error").asText());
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
            throw new LlmException("Flux Ollama illisible", e);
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
            throw new LlmException("Ollama injoignable sur " + baseUrl + " (lancer « ollama serve »)", e);
        } catch (HttpTimeoutException e) {
            throw new LlmException("Ollama n'a pas répondu dans le délai imparti (" + timeout.toSeconds() + " s)", e);
        } catch (IOException e) {
            throw new LlmException("Erreur de communication avec Ollama : " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Appel Ollama interrompu", e);
        }
    }

    private void checkStatus(int status, String body) {
        if (status == 200) {
            return;
        }
        if (status == 404) {
            throw new LlmException("Modèle « " + model + " » introuvable dans Ollama (lancer « ollama pull " + model + " »)");
        }
        throw new LlmException("Ollama a répondu HTTP " + status + " : " + body);
    }
}
