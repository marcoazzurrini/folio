package folio.app

import android.graphics.Color

/** Stored strokes use their original print colors. Only the screen palette changes. */
internal class NotebookColors(
    val background: Int = Color.rgb(253, 252, 248),
    val night: Boolean = false,
) {
    val dots = if (night) 0xff404c48.toInt() else 0xffd5dad3.toInt()
    val surface = if (night) 0xff293632.toInt() else Color.WHITE
    val border = if (night) 0xff495954.toInt() else 0xffd5dad6.toInt()
    val secondary = if (night) 0xffb3c2bc.toInt() else muted
    val selected = if (night) 0xff244c44.toInt() else mint

    fun stroke(original: Int): Int =
        if (!night) original
        else
            when (original) {
                ink -> 0xffe1e6de.toInt()
                green -> 0xff87cfbd.toInt()
                RUST -> 0xffff9979.toInt()
                else -> original
            }

    companion object {
        val RUST = 0xffcb5634.toInt()
        val print = NotebookColors()
    }
}
