package com.revisia.attempt;

import com.revisia.quiz.Question;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Table existante attempt_answers(id, attempt_id, question_id, chosen_option, is_correct). */
@Entity
@Table(name = "attempt_answers")
public class AttemptAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attempt_id", nullable = false)
    private Attempt attempt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @Column(name = "chosen_option")
    private String chosenOption;

    @Column(name = "is_correct", nullable = false)
    private boolean correct;

    protected AttemptAnswer() {
    }

    public AttemptAnswer(Attempt attempt, Question question, String chosenOption, boolean correct) {
        this.attempt = attempt;
        this.question = question;
        this.chosenOption = chosenOption;
        this.correct = correct;
    }

    public Long getId() {
        return id;
    }

    public String getChosenOption() {
        return chosenOption;
    }

    public boolean isCorrect() {
        return correct;
    }
}
