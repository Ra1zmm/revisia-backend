package com.revisia.attempt;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttemptAnswerRepository extends JpaRepository<AttemptAnswer, Long> {

    /** L'étudiant a-t-il déjà soumis une réponse à cette question ? (débloque l'explication IA) */
    @Query("select count(aa) > 0 from AttemptAnswer aa where aa.question.id = :questionId and aa.attempt.student.id = :studentId")
    boolean studentAnswered(@Param("studentId") Long studentId, @Param("questionId") Long questionId);
}
