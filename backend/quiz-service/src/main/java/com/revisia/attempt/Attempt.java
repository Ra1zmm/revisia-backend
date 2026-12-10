package com.revisia.attempt;

import com.revisia.auth.User;
import com.revisia.quiz.Quiz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Table existante attempts(id, quiz_id, student_id, score, total). score = nombre de bonnes réponses. */
@Entity
@Table(name = "attempts")
public class Attempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(nullable = false)
    private Integer score;

    @Column(nullable = false)
    private Integer total;

    protected Attempt() {
    }

    public Attempt(Quiz quiz, User student, int score, int total) {
        this.quiz = quiz;
        this.student = student;
        this.score = score;
        this.total = total;
    }

    public Long getId() {
        return id;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public Long getStudentId() {
        return student.getId();
    }

    public Integer getScore() {
        return score;
    }

    public Integer getTotal() {
        return total;
    }
}
