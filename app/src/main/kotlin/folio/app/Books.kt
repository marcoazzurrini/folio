package folio.app

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlin.math.*

val green = Color.rgb(21, 109, 96)
val paper = Color.rgb(246, 245, 241)
val ink = Color.rgb(34, 39, 37)
val muted = Color.rgb(92, 102, 97)
val mint = Color.rgb(221, 237, 230)

class Book(context: Context, val id: String) {
    val dir = File(context.filesDir, id)
    val epub = File(dir, "book.epub").isFile
    val file = File(dir, if (epub) "book.epub" else "book.pdf")
    val author
        get() = prefs.getString("author", "").orEmpty()

    val progressFraction
        get() = if (epub) prefs.getFloat("bookProgress", 0f) else (page + 1f) / count

    val prefs = context.getSharedPreferences(id, 0)
    val title
        get() = prefs.getString("title", null) ?: "Untitled"

    val count
        get() = prefs.getInt("count", 1)

    var page: Int
        get() = prefs.getInt("page", 0)
        set(value) {
            prefs.edit().putInt("page", value).commit()
        }

    val marks
        get() = prefs.getStringSet("marks", emptySet()).orEmpty().map { it.toInt() }.sorted()

    fun toggleMark() {
        val updated = if (page in marks) marks - page else marks + page
        prefs.edit().putStringSet("marks", updated.map { it.toString() }.toSet()).apply()
    }

    fun renderer(): PdfRenderer {
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return try {
            PdfRenderer(fd)
        } catch (e: Exception) {
            fd.close()
            throw e
        }
    }
}

fun PdfRenderer.bitmap(index: Int, limit: Int): Bitmap =
    openPage(index).use { page ->
        val ratio = limit.toDouble() / max(page.width, page.height).coerceAtLeast(1)
        val image =
            Bitmap.createBitmap(
                max(1, (page.width * ratio).roundToInt()),
                max(1, (page.height * ratio).roundToInt()),
                Bitmap.Config.ARGB_8888,
            )
        image.eraseColor(Color.WHITE)
        page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        image
    }

fun Context.importBook(uri: Uri?): Book {
    val book = Book(this, "book-" + UUID.randomUUID())
    check(book.dir.mkdir())
    try {
        val title =
            if (uri == null) {
                sample(book.file)
                "A field guide to Folio"
            } else {
                checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                    book.file.outputStream().use { input.copyTo(it) }
                }
                contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use {
                        if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
                    } ?: "Imported PDF"
            }
        if (uri != null && book.file.inputStream().use { it.read() == 80 && it.read() == 75 }) {
            check(book.file.renameTo(File(book.dir, "book.epub")))
            val imported = Book(this, book.id)
            try {
                folio.reading.Epub(imported.file).use { publication ->
                    val name = publication.title.ifBlank { title }
                    publication.chapter(0)
                    val cover =
                        publication.cover()?.bytes?.let { bytes ->
                            val opts =
                                BitmapFactory.Options().apply {
                                    inJustDecodeBounds = true
                                    inSampleSize = 1
                                }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                            opts.inJustDecodeBounds = false
                            while (
                                max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 900
                            ) opts.inSampleSize *= 2
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        } ?: guideCover(name, publication.author)
                    File(book.dir, "cover.png").outputStream().use {
                        cover.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    check(
                        imported.prefs
                            .edit()
                            .putString("title", name)
                            .putString("author", publication.author)
                            .putInt("count", publication.count)
                            .commit()
                    )
                }
            } catch (e: Exception) {
                throw EpubImportError(
                    e.message?.takeIf { it.startsWith("Fixed-layout") || it.contains("DRM-free") }
                        ?: "Cannot open this EPUB. Choose a valid, DRM-free reflowable book."
                )
            }
            return imported
        }
        book.renderer().use { pdf ->
            require(pdf.pageCount > 0)
            val cover = if (uri == null) guideCover() else pdf.bitmap(0, 480)
            File(book.dir, "cover.png").outputStream().use {
                cover.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            check(
                book.prefs.edit().putString("title", title).putInt("count", pdf.pageCount).commit()
            )
        }
        return book
    } catch (e: Exception) {
        book.dir.deleteRecursively()
        throw e
    }
}

class EpubImportError(message: String) : Exception(message)

private fun guideCover(name: String? = null, author: String = ""): Bitmap {
    val cover = Bitmap.createBitmap(480, 650, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(cover)
    canvas.drawColor(0xff103f39.toInt())
    val brush =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paper
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = 62f
        }
    if (name == null) {
        canvas.drawText("A field guide", 36f, 92f, brush)
        canvas.drawText("to Folio", 36f, 159f, brush)
    } else {
        val paint = android.text.TextPaint(brush).apply { textSize = 44f }
        canvas.save()
        canvas.translate(36f, 22f)
        android.text.StaticLayout.Builder.obtain(name, 0, name.length, paint, 406)
            .setMaxLines(3)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
            .draw(canvas)
        canvas.restore()
    }
    brush.typeface = Typeface.DEFAULT_BOLD
    brush.textSize = 16f
    brush.color = 0xffa3e6cf.toInt()
    canvas.drawText(
        if (name == null) "R E A D I N G     /     S T U D Y"
        else author.take(38).ifBlank { "E P U B" },
        38f,
        210f,
        brush,
    )
    brush.style = Paint.Style.STROKE
    brush.strokeWidth = 1.6f
    repeat(48) {
        canvas.rotate(3.75f, 240f, 442f)
        canvas.drawOval(56f, 355f, 424f, 529f, brush)
    }
    return cover
}

private fun sample(file: File) {
    val doc = PdfDocument()
    try {
        val sections =
            listOf(
                "A field guide to Folio" to
                    listOf(
                        "Swipe left to turn the page. Swipe right to go back.",
                        "Tap the page to reveal the reading tools. Pinch to zoom,",
                        "then move around the page with one finger.",
                        "Double-tap to zoom in or return to the whole page.",
                    ),
                "Thinking on paper" to
                    listOf(
                        "Tap Study to open your notebook alongside the book.",
                        "Write with your pen. Use two fingers to move and zoom.",
                        "Tap Clip. Draw a box around the diagram below.",
                        "Drag the selection into your notes or tap it to place it.",
                    ),
                "Finding your way back" to
                    listOf(
                        "Tap a clipped figure with your finger to revisit its page.",
                        "Tap the bookmark icon to save a page, then tap the list.",
                        "Choose Library to import another PDF from Files.",
                        "Your pages and notes stay on this tablet.",
                    ),
            )
        sections.forEachIndexed { index, (title, lines) ->
            val p = doc.startPage(PdfDocument.PageInfo.Builder(600, 800, index + 1).create())
            val c = p.canvas
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            fun text(s: String, y: Float, size: Float, color: Int = ink) {
                brush.color = color
                brush.textSize = size
                c.drawText(s, 48f, y, brush)
            }
            brush.typeface = Typeface.DEFAULT_BOLD
            text("F O L I O      /      0${index+1}", 64f, 13f, green)
            brush.typeface = Typeface.SERIF
            text(title, 148f, 40f)
            lines.forEachIndexed { j, s -> text(s, 215f + j * 32, 19f) }
            brush.color = if (index == 1) mint else green
            c.drawRoundRect(48f, 372f, 552f, 692f, 16f, 16f, brush)
            if (index == 1) {
                brush.color = green
                brush.strokeWidth = 2f
                c.drawLine(300f, 467f, 168f, 594f, brush)
                c.drawLine(300f, 467f, 432f, 594f, brush)
                for ((x, y, s) in
                    listOf(
                        Triple(300f, 467f, "Read"),
                        Triple(168f, 594f, "Sketch"),
                        Triple(432f, 594f, "Recall"),
                    )) {
                    brush.color = green
                    c.drawCircle(x, y, 57f, brush)
                    brush.color = Color.WHITE
                    c.drawText(s, x - brush.measureText(s) / 2, y + 6, brush)
                }
            } else {
                brush.style = Paint.Style.STROKE
                brush.strokeWidth = 1.5f
                brush.color = mint
                repeat(32) {
                    c.save()
                    c.rotate(it * 5.625f, 300f, 532f)
                    c.drawOval(166f, if (index == 0) 478f else 434f, 434f, 586f, brush)
                    c.restore()
                }
                brush.style = Paint.Style.FILL
            }
            text("Folio     •     ${index+1} / 3", 755f, 14f, muted)
            doc.finishPage(p)
        }
        file.outputStream().use { doc.writeTo(it) }
    } finally {
        doc.close()
    }
}

// Render two adjacent pages into a single bounded bitmap without stretching mixed page sizes.
fun PdfRenderer.spread(index: Int): Bitmap {
    fun ratio(i: Int) = openPage(i).use { it.width.toFloat() / it.height.coerceAtLeast(1) }
    val first = ratio(index)
    val second = ratio(index + 1)
    val height = min(1920, (3072 / (first + second)).toInt()).coerceAtLeast(1)
    val seam = (height * first).roundToInt().coerceAtLeast(1)
    val width = seam + 1 + (height * second).roundToInt().coerceAtLeast(1)
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    image.eraseColor(Color.WHITE)
    openPage(index).use {
        it.render(image, Rect(0, 0, seam, height), null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    }
    openPage(index + 1).use {
        it.render(
            image,
            Rect(seam + 1, 0, width, height),
            null,
            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
        )
    }
    Canvas(image)
        .drawLine(
            seam.toFloat(),
            0f,
            seam.toFloat(),
            height.toFloat(),
            Paint().apply { color = Color.LTGRAY },
        )
    return image
}
