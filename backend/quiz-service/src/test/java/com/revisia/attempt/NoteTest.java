package com.revisia.attempt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NoteTest {

    @Test
    void noteSur20() {
        assertEquals(20.0, AttemptService.noteSur20(5, 5));
        assertEquals(13.3, AttemptService.noteSur20(2, 3));
        assertEquals(0.0, AttemptService.noteSur20(0, 4));
        assertEquals(0.0, AttemptService.noteSur20(0, 0));
    }
}
