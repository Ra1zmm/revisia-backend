package com.revisia.course;

import com.revisia.auth.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Existing table courses(id, teacher_id, title, content, difficulty). */
@Entity
@Table(name = "courses")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    @Column(nullable = false)
    private String title;

    /** Text extracted from the PDF. */
    @Column(columnDefinition = "text")
    private String content;

    private String difficulty;

    protected Course() {
    }

    public Course(User teacher, String title, String content, String difficulty) {
        this.teacher = teacher;
        this.title = title;
        this.content = content;
        this.difficulty = difficulty;
    }

    public Long getId() {
        return id;
    }

    public User getTeacher() {
        return teacher;
    }

    /** Teacher id without loading the User entity (LAZY proxy). */
    public Long getTeacherId() {
        return teacher.getId();
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public String getDifficulty() {
        return difficulty;
    }
}
