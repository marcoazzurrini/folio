package folio.reading

import kotlin.test.*

class PageViewportTest {
    private val right = Bounds(787.0, 0.0, 1480.0, 924.0)
    private val upper = Bounds(0.0, 0.0, 924.0, 894.0)
    private val page = PageViewport(600, 800, right)
    private val figure = PageRegion(Bounds(.25, .4, .75, .6))

    private fun checkBounds(expected: Bounds, actual: Bounds?) {
        assertNotNull(actual)
        assertEquals(expected.left, actual.left, 1e-8)
        assertEquals(expected.top, actual.top, 1e-8)
        assertEquals(expected.right, actual.right, 1e-8)
        assertEquals(expected.bottom, actual.bottom, 1e-8)
    }

    @Test fun pennaStudyLayout() {
        checkBounds(right, page.project(PageRegion.Full))
        checkBounds(Bounds(960.25, 369.6, 1306.75, 554.4), page.project(figure))
        checkBounds(Bounds(126.75, 0.0, 797.25, 894.0), PageViewport(600, 800, upper).project(PageRegion.Full))
    }

    @Test fun linkedRegionSurvivesRotationCropZoomAndPan() {
        val link = assertNotNull(page.capture(Bounds(960.25, 369.6, 1306.75, 554.4)))
        val rotated = PageViewport(600, 800, upper, PageRegion(Bounds(.1, .2, .9, .8)), 1.4, 20.0, -30.0)
        val pixels = assertNotNull(rotated.project(link))
        checkBounds(figure.normalized, rotated.capture(pixels)?.normalized)
    }

    @Test fun gutterAndNotebookDoNotBecomePdfContent() {
        assertNull(page.capture(Bounds(0.0, 0.0, 787.0, 200.0)))
        val portrait = PageViewport(600, 800, upper)
        assertNull(portrait.capture(Bounds(0.0, 0.0, 50.0, 200.0)))
        checkBounds(Bounds(0.0, 0.0, .5, .5), page.capture(Bounds(10.0, -40.0, 1133.5, 462.0))?.normalized)
    }

    @Test fun panStopsAtPaperEdge() {
        val zoomed = PageViewport(600, 800, right, zoom = 2.0, panX = 9999.0, panY = -9999.0)
        checkBounds(Bounds(0.0, .5, .5, 1.0), zoomed.capture(right)?.normalized)
        assertNull(zoomed.project(PageRegion(Bounds(.6, 0.0, .9, .2))))
    }

    @Test fun rejectsInvalidGeometry() {
        assertFailsWith<IllegalArgumentException> { PageViewport(600, 800, right, zoom = 5.946931742538699E307) }
        assertFailsWith<IllegalArgumentException> { PageViewport(0, 800, right) }
        assertFailsWith<IllegalArgumentException> { PageRegion(Bounds(-.1, .2, .9, .8)) }
        assertFailsWith<IllegalArgumentException> { PageViewport(600, 800, right, zoom = Double.NaN) }
    }
}
