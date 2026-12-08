package com.revisia.quiz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Existing table questions(id, quiz_id, text, option_a..option_d, correct_option, explanation). */
@Entity
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @Column(nullable = false, columnDefinition = "text")
    private String text;

    @Column(name = "option_a", nullable = false)
    private String optionA;

    @Column(name = "option_b", nullable = false)
    private String optionB;

    @Column(name = "option_c", nullable = false)
    private String optionC;

    @Column(name = "option_d", nullable = false)
    private String optionD;

    /** "A", "B", "C" or "D". */
    @Column(name = "correct_option", nullable = false)
    private String correctOption;

    @Column(columnDefinition = "text")
    private String explanation;

    protected Question() {
    }

    public Question(Quiz quiz, String text, String optionA, String optionB, String optionC, String optionD,
                    String correctOption, String explanation) {
        this.quiz = quiz;
        update(text, optionA, optionB, optionC, optionD, correctOption, explanation);
    }

    public final void update(String text, String optionA, String optionB, String optionC, String optionD,
                             String correctOption, String explanation) {
        this.text = text;
        this.optionA = optionA;
        this.optionB = optionB;
        this.optionC = optionC;
        this.optionD = optionD;
        this.correctOption = correctOption;
        this.explanation = explanation;
    }

    public Long getId() {
        return id;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public String getText() {
        return text;
    }

    public String getOptionA() {
        return optionA;
    }

    public String getOptionB() {
        return optionB;
    }

    public String getOptionC() {
        return optionC;
    }

    public String getOptionD() {
        return optionD;
    }

    /** Normalized letter (tolerates a space-padded CHAR(1) or a lowercase letter in the database). */
    public String getCorrectOption() {
        return correctOption == null ? null : correctOption.trim().toUpperCase();
    }

    public String getExplanation() {
        return explanation;
    }

    public String optionText(String letter) {
        return switch (letter) {
            case "A" -> optionA;
            case "B" -> optionB;
            case "C" -> optionC;
            case "D" -> optionD;
            default -> null;
        };
    }
}
