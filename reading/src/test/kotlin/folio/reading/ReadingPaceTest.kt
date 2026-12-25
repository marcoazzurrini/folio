package folio.reading

import kotlin.test.*

class ReadingPaceTest {
    @Test
    fun practiceRespectsFeedback() {
        assertEquals(126, ReadingPace.adjust(120, true))
        assertEquals(102, ReadingPace.adjust(120, false))
        for (rate in 40..400) {
            assertTrue(ReadingPace.adjust(rate, true) in rate..400)
            assertTrue(ReadingPace.adjust(rate, false) in 40..rate)
        }
    }

    @Test
    fun pauseResumeAndReveal() {
        val pace = ReadingPace()
        pace.play(100)
        assertEquals(1.0, pace.words(600, 120))
        pace.pause(850)
        assertEquals(1.5, pace.words(9500, 120))
        pace.play(10000)
        assertEquals(2.0, pace.words(10250, 120))
        pace.reset()
        assertFalse(pace.running)
        assertEquals(0.0, pace.words(20000, 120))
    }
}
