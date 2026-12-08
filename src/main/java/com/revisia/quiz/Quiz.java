package com.revisia.quiz;

import com.revisia.auth.User;
import com.revisia.course.Course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Existing table quizzes(id, course_id, teacher_id, title, status). Status values stay in French to match the database. */
@Entity
@Table(name = "quizzes")
public class Quiz {

    /** AI generation in progress. */
    public static final String EN_GENERATION = "EN_GENERATION";
    /** Generated (draft), waiting for the teacher's review. */
    public static final String BROUILLON = "BROUILLON";
    /** Reviewed and published by the teacher (never automatically). */
    public static final String PUBLIE = "PUBLIE";
    /** Generation failed (Ollama unavailable, invalid response...). */
    public static final String ECHEC = "ECHEC";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String status;

    protected Quiz() {
    }

    public Quiz(Course course, User teacher, String title) {
        this.course = course;
        this.teacher = teacher;
        this.title = title;
        this.status = EN_GENERATION;
    }

    public Long getId() {
        return id;
    }

    public Course getCourse() {
        return course;
    }

    public Long getCourseId() {
        return course.getId();
    }

    public Long getTeacherId() {
        return teacher.getId();
    }

    public String getTitle() {
        return title;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isPublished() {
        return PUBLIE.equals(status);
    }
}
