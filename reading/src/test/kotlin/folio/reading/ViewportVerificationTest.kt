package folio.reading

import java.util.Random
import kotlin.test.*

private fun generated(body: (Random) -> Unit) {
    val seed = System.getProperty("folio.seed", "20261224").toLong()
    val count = System.getProperty("folio.cases", "2000").toInt()
    require(count in 1..1_000_000)
    val random = Random(seed)
    repeat(count) { index ->
        try {
            body(random)
        } catch (failure: Exception) {
            throw AssertionError("Replay with -Pseed=$seed -Pcases=${index + 1}", failure)
        } catch (failure: AssertionError) {
            throw AssertionError("Replay with -Pseed=$seed -Pcases=${index + 1}", failure)
        }
    }
}

private fun same(expected: Bounds, actual: Bounds?) {
    assertNotNull(actual)
    assertEquals(expected.left, actual.left, 1e-7)
    assertEquals(expected.top, actual.top, 1e-7)
    assertEquals(expected.right, actual.right, 1e-7)
    assertEquals(expected.bottom, actual.bottom, 1e-7)
}

class ViewportPropertiesTest {
    @Test fun visiblePaperRetainsAspectAndClipsToPane() = generated { rng ->
        val w = 1 + rng.nextInt(5000)
        val h = 1 + rng.nextInt(5000)
        val x = rng.nextDouble() * 2000
        val y = rng.nextDouble() * 2000
        val pane = Bounds(x, y, x + 1 + rng.nextInt(3000), y + 1 + rng.nextInt(3000))
        val crop = PageRegion(Bounds(rng.nextDouble() * .4, rng.nextDouble() * .4,
            .6 + rng.nextDouble() * .4, .6 + rng.nextDouble() * .4))
        val fit = PageViewport(w, h, pane, crop)
        val paper = assertNotNull(fit.project(PageRegion.Full))
        assertEquals(1.0, maxOf(paper.width / pane.width, paper.height / pane.height), 1e-8)
        assertEquals(1.0, (paper.width / paper.height) / (w * crop.normalized.width / (h * crop.normalized.height)), 1e-7)
        same(crop.normalized, fit.capture(pane)?.normalized)
        val zoom = PageViewport(w, h, pane, crop, 1 + rng.nextDouble() * 20,
            rng.nextGaussian() * 5000, rng.nextGaussian() * 5000)
        val visible = assertNotNull(zoom.project(PageRegion.Full))
        assertTrue(visible.left >= pane.left && visible.top >= pane.top)
        assertTrue(visible.right <= pane.right && visible.bottom <= pane.bottom)
        val saved = assertNotNull(zoom.capture(visible))
        same(visible, zoom.project(saved))
        assertNull(zoom.capture(Bounds(x - 100, y, x, pane.bottom)))
    }
}

class ViewportFuzzTest {
    @Test fun boundarySelections() = generated { rng ->
        val pane = Bounds(787.0, 0.0, 1480.0, 924.0)
        val page = PageViewport(600, 800, pane)
        val edge = listOf(787.0, 900.0, 1479.0, 1480.0)[rng.nextInt(4)]
        val end = if (rng.nextBoolean()) Math.nextUp(edge) else edge + rng.nextDouble() * 800
        val selection = Bounds(edge, 5.0, end, 900.0)
        val clip = page.capture(selection)
        if (edge >= pane.right) assertNull(clip)
        else if (end - edge >= 1.0) assertNotNull(clip)
        if (clip != null) same(Bounds(edge, 5.0, minOf(end, pane.right), 900.0), page.project(clip))
    }

    @Test fun arbitraryZoomBitsCannotProduceABrokenViewport() = generated { rng ->
        val zoom = Double.fromBits(rng.nextLong())
        val pane = Bounds(0.0, 0.0, 600.0, 800.0)
        val page = try {
            PageViewport(600, 800, pane, zoom = zoom)
        } catch (invalid: IllegalArgumentException) {
            assertFalse(zoom.isFinite() && zoom >= 1 && (zoom * 800).isFinite(), "Rejected zoom $zoom")
            return@generated
        }
        assertTrue(zoom.isFinite() && zoom >= 1 && (zoom * 800).isFinite(), "Invalid zoom accepted $zoom")
        same(pane, page.project(PageRegion.Full))
    }
}
