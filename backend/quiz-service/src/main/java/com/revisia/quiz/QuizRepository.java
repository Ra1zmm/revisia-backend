package com.revisia.quiz;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuizRepository extends JpaRepository<Quiz, Long> {

    List<Quiz> findByStatusOrderByIdDesc(String status);

    List<Quiz> findByTeacher_IdOrderByIdDesc(Long teacherId);

    @Modifying
    @Query("update Quiz q set q.status = :to where q.status = :from")
    int updateStatus(@Param("from") String from, @Param("to") String to);
}
