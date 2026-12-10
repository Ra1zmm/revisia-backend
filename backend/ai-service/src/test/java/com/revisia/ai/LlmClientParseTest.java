package com.revisia.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.revisia.ai.LlmClient.LlmException;
import com.revisia.ai.LlmClient.LlmQuestion;

class LlmClientParseTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesValidQuestionsAndCleansPrefixes() {
        String raw = """
                Voici le quiz : {"questions":[
                  {"question":"Capitale de la France ?","options":{"A":"A) Paris","B":"Lyon","C":"Lille","D":"Nice"},
                   "correct":"a","explanation":"Paris est la capitale."},
                  {"question":"2+2 ?","options":["3","4","5","6"],"correct":"4","explanation":"Addition."}
                ]}""";
        List<LlmQuestion> qs = LlmClient.parseQuestions(mapper, raw, 10);
        assertEquals(2, qs.size());
        assertEquals("Paris", qs.get(0).optionA());
        assertEquals("A", qs.get(0).correctOption());
        assertEquals("B", qs.get(1).correctOption()); // bonne réponse donnée par son texte
    }

    @Test
    void dropsIncompleteOrAmbiguousQuestions() {
        String raw = """
                {"questions":[
                  {"question":"Sans explication","options":{"A":"1","B":"2","C":"3","D":"4"},"correct":"A"},
                  {"question":"Doublon","options":{"A":"x","B":"x","C":"y","D":"z"},"correct":"A","explanation":"e"},
                  {"question":"Lettre invalide","options":{"A":"1","B":"2","C":"3","D":"4"},"correct":"E","explanation":"e"},
                  {"question":"Trois options","options":["1","2","3"],"correct":"A","explanation":"e"},
                  {"question":"OK","options":{"A":"1","B":"2","C":"3","D":"4"},"correct":"D","explanation":"ok"}
                ]}""";
        List<LlmQuestion> qs = LlmClient.parseQuestions(mapper, raw, 10);
        assertEquals(1, qs.size());
        assertEquals("OK", qs.get(0).text());
    }

    @Test
    void respectsRequestedCount() {
        String one = "{\"question\":\"Q%d\",\"options\":{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"},\"correct\":\"A\",\"explanation\":\"e\"}";
        String raw = "{\"questions\":[" + one.formatted(1) + "," + one.formatted(2) + "," + one.formatted(3) + "]}";
        assertEquals(2, LlmClient.parseQuestions(mapper, raw, 2).size());
    }

    @Test
    void neverInventsQuestionsOnGarbage() {
        assertThrows(LlmException.class, () -> LlmClient.parseQuestions(mapper, "désolé, je ne peux pas", 5));
        assertThrows(LlmException.class, () -> LlmClient.parseQuestions(mapper, "{\"questions\":[]}", 5));
        assertThrows(LlmException.class, () -> LlmClient.parseQuestions(mapper,
                "{\"questions\":[{\"question\":\"x\"}]}", 5));
    }
}
