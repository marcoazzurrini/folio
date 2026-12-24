package folio.reading

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.*

/** Independent pixel fixture for the link contract, without requiring Android. */
class RasterIntegrationTest {
    @Test fun projectedClipContainsTheSameFigureAfterRotation() {
        val source = BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB)
        val ink = source.createGraphics()
        try {
            ink.color = Color.WHITE
            ink.fillRect(0, 0, 600, 800)
            ink.color = Color.BLUE
            ink.fillRect(150, 320, 300, 160)
        } finally {
            ink.dispose()
        }
        val link = assertNotNull(PageViewport(600, 800, Bounds(787.0, 0.0, 1480.0, 924.0))
            .capture(Bounds(960.25, 369.6, 1306.75, 554.4)))
        val target = BufferedImage(924, 1480, BufferedImage.TYPE_INT_RGB)
        val canvas = target.createGraphics()
        try {
            // Fixed portrait fixture, 720 x 960 centered in the upper pane.
            canvas.drawImage(source, 102, 0, 720, 960, null)
        } finally {
            canvas.dispose()
        }
        val region = assertNotNull(PageViewport(600, 800, Bounds(0.0, 0.0, 924.0, 960.0)).project(link))
        var count = 0
        for (y in 0 until target.height) for (x in 0 until target.width) {
            val inside = x + .5 >= region.left && x + .5 < region.right &&
                y + .5 >= region.top && y + .5 < region.bottom
            val blue = target.getRGB(x, y) == Color.BLUE.rgb
            if (blue) count++
            if (inside != blue) fail("Figure mismatch at ($x, $y), projected $region")
        }
        assertEquals(360 * 192, count)
        println("Matched $count figure pixels at $region, no background pixels included")
    }
}
