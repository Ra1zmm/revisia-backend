package com.revisia.attempt;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttemptRepository extends JpaRepository<Attempt, Long> {

    @Query("select a from Attempt a join fetch a.quiz where a.student.id = :studentId order by a.id desc")
    List<Attempt> findByStudentWithQuiz(@Param("studentId") Long studentId);
}
