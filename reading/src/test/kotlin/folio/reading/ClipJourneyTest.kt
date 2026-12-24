package folio.reading

import kotlin.test.*

class ClipJourneyTest {
    @Test fun captureRotateAndReturn() {
        // A 600 x 800 page has a figure from (150, 320) to (450, 480).
        val right = PageViewport(600, 800, Bounds(787.0, 0.0, 1480.0, 924.0))
        val selected = Bounds(960.25, 369.6, 1306.75, 554.4)
        val link = assertNotNull(right.capture(selected))
        // In portrait, trim 10% on both sides. Height limits scale to 894/800.
        val upper = PageViewport(600, 800, Bounds(0.0, 0.0, 924.0, 894.0),
            PageRegion(Bounds(.1, 0.0, .9, 1.0)))
        val projected = assertNotNull(upper.project(link))
        assertEquals(294.375, projected.left, 1e-8)
        assertEquals(357.6, projected.top, 1e-8)
        assertEquals(629.625, projected.right, 1e-8)
        assertEquals(536.4, projected.bottom, 1e-8)
        val returned = assertNotNull(right.project(assertNotNull(upper.capture(projected))))
        assertEquals(selected, returned)
        println("Landscape $selected -> source $link -> portrait $projected -> landscape $returned")
    }
}
