package com.revisia.quiz;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    List<Question> findByQuiz_IdOrderByIdAsc(Long quizId);

    long countByQuiz_Id(Long quizId);

    @Query("select q.quiz.id, count(q) from Question q where q.quiz.id in :quizIds group by q.quiz.id")
    List<Object[]> countByQuizIds(@Param("quizIds") Collection<Long> quizIds);
}
