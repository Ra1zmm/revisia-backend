package com.revisia.attempt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GradeTest {

    @Test
    void gradeOutOf20() {
        assertEquals(20.0, AttemptService.gradeOutOf20(5, 5));
        assertEquals(13.3, AttemptService.gradeOutOf20(2, 3));
        assertEquals(0.0, AttemptService.gradeOutOf20(0, 4));
        assertEquals(0.0, AttemptService.gradeOutOf20(0, 0));
    }
}
