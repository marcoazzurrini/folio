package folio.app

import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.*
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    val settings by lazy { getSharedPreferences("library", 0) }
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var root: FrameLayout
    private var reader: Reader? = null
    var notebook: Notebook? = null
        private set

    private var tools: LinearLayout? = null
    private var landscape = false
    private var filter = "Library"
    private var importing = false
    private val fill = -1
    private val wrap = -2

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun shape(color: Int, r: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(r).toFloat()
        }

    private fun label(s: String, size: Int = 16, col: Int = ink, serif: Boolean = false) =
        TextView(this).apply {
            text = s
            textSize = size.toFloat()
            setTextColor(col)
            typeface = if (serif) Typeface.SERIF else Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun row(vertical: Boolean = false) =
        LinearLayout(this).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun LinearLayout.space() =
        addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 0, 1f))

    private fun LinearLayout.gap(v: Int) = addView(View(this@MainActivity), dp(v), dp(v))

    private fun action(
        s: String,
        selected: Boolean = false,
        primary: Boolean = false,
        run: () -> Unit,
    ) =
        label(s, 15, if (primary) Color.WHITE else if (selected) green else ink).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            minWidth = dp(48)
            setPadding(dp(15), 0, dp(15), 0)
            background =
                shape(if (primary) green else if (selected) mint else Color.TRANSPARENT, 25)
            isFocusable = true
            setOnClickListener { run() }
            setOnTouchListener { v, e ->
                val pressed = e.actionMasked == MotionEvent.ACTION_DOWN
                if (
                    pressed ||
                        e.actionMasked == MotionEvent.ACTION_UP ||
                        e.actionMasked == MotionEvent.ACTION_CANCEL
                )
                    v.animate()
                        .scaleX(if (pressed) .97f else 1f)
                        .scaleY(if (pressed) .97f else 1f)
                        .alpha(if (pressed) .7f else 1f)
                        .setDuration(120)
                        .start()
                false
            }
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root = FrameLayout(this)
        root.setBackgroundColor(paper)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val pad =
                insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
            v.setPadding(pad.left, pad.top, pad.right, pad.bottom)
            insets
        }
        setContentView(root)
        window.insetsController?.setSystemBarsAppearance(
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                navigateBack()
            }
        }
        landscape = resources.configuration.orientation == 2
        val id = settings.getString("active", null)
        if (id != null && File(filesDir, "$id/book.pdf").exists()) open(Book(this, id))
        else library()
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        landscape = c.orientation == 2
        if (reader != null) workspace() else library()
    }

    // API 33+ uses the dispatcher registered in onCreate. Older devices need this callback.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Legacy back on API 31 and 32") override fun onBackPressed() = navigateBack()

    private fun navigateBack() {
        when {
            reader?.clipping == true -> reader?.cancelClip()
            tools != null -> hideTools()
            reader != null -> library()
            else -> finish()
        }
    }

    override fun onDestroy() {
        reader?.close()
        io.shutdown()
        super.onDestroy()
    }

    private fun choose(title: String, items: List<String>, select: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(items.toTypedArray()) { _, n -> select(n) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun prompt(
        title: String,
        current: String = "",
        numeric: Boolean = false,
        done: (String) -> Unit,
    ) {
        val edit =
            EditText(this).apply {
                if (numeric) inputType = 2
                setText(current)
                selectAll()
            }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(edit)
            .setPositiveButton("OK") { _, _ -> done(edit.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun books() =
        filesDir
            .listFiles()
            .orEmpty()
            .filter { it.name.startsWith("book-") }
            .map { Book(this, it.name) }
            .filter { it.file.exists() && it.prefs.contains("count") }
            .sortedByDescending { it.prefs.getLong("opened", 0) }

    private fun library() {
        reader?.close()
        reader = null
        notebook = null
        tools = null
        settings.edit().remove("active").apply()
        root.removeAllViews()
        val all = books()
        val collections =
            all.mapNotNull { it.prefs.getString("collection", null) }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        val tabs = listOf("Library", "Favorites", "Notebooks", "Finished") + collections
        if (filter !in tabs) filter = "Library"
        val visible =
            all.filter {
                when (filter) {
                    "Library" -> true
                    "Favorites" -> it.prefs.getBoolean("favorite", false)
                    "Notebooks" -> File(it.dir, "notebook").exists()
                    "Finished" -> it.page == it.count - 1
                    else -> it.prefs.getString("collection", "") == filter
                }
            }
        val shell = row()
        root.addView(shell, fill, fill)
        fun brand() =
            row().apply {
                addView(
                    ImageView(this@MainActivity).apply { setImageResource(R.drawable.folio) },
                    dp(35),
                    dp(35),
                )
                gap(10)
                addView(label("Folio", 32, ink, true))
            }
        if (landscape) {
            val side =
                row(true).apply {
                    gravity = Gravity.TOP
                    setPadding(dp(20), dp(32), dp(20), dp(24))
                    setBackgroundColor(0xffedeee9.toInt())
                    addView(brand())
                    gap(36)
                    tabs.forEachIndexed { j, name ->
                        if (j == 4) {
                            gap(24)
                            addView(label("  COLLECTIONS", 12, muted))
                            gap(12)
                        }
                        addView(
                            action(name, name == filter) {
                                    filter = name
                                    library()
                                }
                                .apply { gravity = Gravity.CENTER_VERTICAL },
                            fill,
                            dp(52),
                        )
                    }
                }
            shell.addView(
                ScrollView(this).apply {
                    setBackgroundColor(0xffedeee9.toInt())
                    addView(side)
                },
                dp(246),
                fill,
            )
        }
        val content =
            row(true).apply {
                gravity = Gravity.TOP
                setPadding(dp(44), dp(26), dp(44), dp(36))
            }
        shell.addView(
            ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(0, fill, 1f),
        )
        if (!landscape) {
            content.addView(brand())
            content.gap(20)
        }
        val header = row()
        if (!landscape)
            header.addView(
                action("☰") {
                    choose("Collections", tabs) {
                        filter = tabs[it]
                        library()
                    }
                }
            )
        header.addView(
            label(filter, 40, ink, true).apply { maxLines = 1 },
            LinearLayout.LayoutParams(0, wrap, 1f),
        )
        header.addView(
            action("Search") {
                prompt("Find a book") { q ->
                    val result = all.filter { it.title.contains(q, true) }
                    if (result.isEmpty()) toast("No matching titles")
                    else choose("Results", result.map { it.title }) { open(result[it]) }
                }
            }
        )
        header.addView(action("Settings") { preferences() })
        header.gap(8)
        header.addView(
            action(if (importing) "Opening…" else "＋ Add PDF", primary = true) {
                if (!importing)
                    startActivityForResult(
                        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "application/pdf"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        },
                        12,
                    )
            }
        )
        content.addView(header, fill, wrap)
        content.gap(30)
        if (visible.isEmpty()) {
            content.gap(72)
            content.addView(
                row(true).apply {
                    gravity = Gravity.CENTER
                    addView(
                        ImageView(this@MainActivity).apply { setImageResource(R.drawable.folio) },
                        dp(92),
                        dp(92),
                    )
                    gap(24)
                    addView(
                        label(
                            if (all.isEmpty()) "Your reading space" else "No books here yet",
                            36,
                            ink,
                            true,
                        ),
                        wrap,
                        wrap,
                    )
                    gap(12)
                    addView(
                        label(
                            if (all.isEmpty())
                                "Add a PDF or explore the guide with your notebook open."
                            else "Long-press a book in Library to organize it.",
                            17,
                            muted,
                        ),
                        wrap,
                        wrap,
                    )
                    gap(24)
                    addView(
                        action(
                            if (all.isEmpty()) "Open sample book" else "All books",
                            primary = true,
                        ) {
                            if (all.isEmpty()) import(null)
                            else {
                                filter = "Library"
                                library()
                            }
                        },
                        wrap,
                        wrap,
                    )
                },
                fill,
                wrap,
            )
            return
        }
        val latest = visible.first()
        content.addView(label("Continue reading", 21))
        content.gap(18)
        val hero = row()
        hero.addView(cover(latest), dp(155), dp(207))
        hero.gap(30)
        hero.addView(
            row(true).apply {
                addView(label("PAGE ${latest.page+1}   /   ${latest.count}", 13, green))
                gap(8)
                addView(label(latest.title, 31, ink, true).apply { maxLines = 2 })
                gap(14)
                addView(progress(latest), dp(290), dp(5))
                gap(18)
                addView(
                    row().apply {
                        addView(action("Resume", primary = true) { open(latest) })
                        gap(8)
                        addView(action("Study") { open(latest, true) })
                        addView(action("•••") { organize(latest) })
                    }
                )
            },
            LinearLayout.LayoutParams(0, wrap, 1f),
        )
        content.addView(hero, fill, wrap)
        content.gap(32)
        content.addView(View(this).apply { setBackgroundColor(0xffdfe1db.toInt()) }, fill, dp(1))
        content.gap(22)
        content.addView(label("All books   ·   ${visible.size}", 21))
        content.gap(18)
        val cols = if (landscape) 5 else 4
        visible.chunked(cols).forEach { group ->
            val cells = row().apply { gravity = Gravity.TOP }
            for (j in 0 until cols) {
                val cell =
                    row(true).apply {
                        gravity = Gravity.TOP
                        setPadding(0, 0, dp(20), dp(25))
                    }
                group.getOrNull(j)?.let { b ->
                    cell.addView(cover(b), fill, dp(222))
                    cell.gap(12)
                    cell.addView(progress(b), fill, dp(3))
                    cell.gap(9)
                    cell.addView(label(b.title, 16).apply { maxLines = 2 })
                    cell.gap(4)
                    cell.addView(label("Page ${b.page+1} of ${b.count}", 14, muted))
                    cell.setOnClickListener { open(b) }
                    cell.setOnLongClickListener {
                        organize(b)
                        true
                    }
                }
                cells.addView(cell, LinearLayout.LayoutParams(0, wrap, 1f))
            }
            content.addView(cells, fill, wrap)
        }
    }

    private fun cover(b: Book) =
        ImageView(this).apply {
            setBackgroundColor(Color.WHITE)
            elevation = dp(3).toFloat()
            contentDescription = b.title
            setOnClickListener { open(b) }
            setOnLongClickListener {
                organize(b)
                true
            }
            io.execute {
                val bitmap = BitmapFactory.decodeFile(File(b.dir, "cover.png").path)
                runOnUiThread { setImageBitmap(bitmap) }
            }
        }

    private fun progress(b: Book) =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = b.count
            progress = b.page + 1
            progressTintList = android.content.res.ColorStateList.valueOf(green)
        }

    private fun organize(b: Book) {
        val fav = b.prefs.getBoolean("favorite", false)
        choose(
            b.title,
            listOf(
                if (fav) "Remove from favorites" else "Add to favorites",
                "Set collection",
                "Rename",
                "Delete local copy",
            ),
        ) { n ->
            when (n) {
                0 -> {
                    b.prefs.edit().putBoolean("favorite", !fav).apply()
                    library()
                }
                1 ->
                    prompt("Collection name", b.prefs.getString("collection", "").orEmpty()) {
                        b.prefs.edit().putString("collection", it).apply()
                        library()
                    }
                2 ->
                    prompt("Title", b.title) {
                        if (it.isNotBlank()) b.prefs.edit().putString("title", it).apply()
                        library()
                    }
                else ->
                    AlertDialog.Builder(this)
                        .setTitle("Delete book and notes?")
                        .setMessage(
                            "This deletes the imported copy and its entire notebook. The original PDF stays in Files."
                        )
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            b.dir.deleteRecursively()
                            deleteSharedPreferences(b.id)
                            library()
                        }
                        .show()
            }
        }
    }

    private fun preferences() {
        val keys = listOf("vertical", "right", "pen", "spread")
        val values = keys.map { settings.getBoolean(it, it == "spread") }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("Reading preferences")
            .setMultiChoiceItems(
                arrayOf(
                    "Vertical page turns",
                    "Notebook on the right",
                    "Only draw with a stylus",
                    "Two-page landscape reading",
                ),
                values,
            ) { _, i, on ->
                settings.edit().putBoolean(keys[i], on).apply()
            }
            .setPositiveButton("Done", null)
            .setOnDismissListener { if (reader != null) workspace() }
            .show()
    }

    @Deprecated("System file picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 13 && resultCode == RESULT_OK) data?.data?.let { notebook?.export(it) }
        if (requestCode == 12 && resultCode == RESULT_OK) data?.data?.let { import(it) }
    }

    private fun import(uri: Uri?) {
        if (importing) return
        importing = true
        library()
        io.execute {
            val result = runCatching { importBook(uri) }
            runOnUiThread {
                importing = false
                if (!isDestroyed && reader == null) {
                    result
                        .onSuccess {
                            filter = "Library"
                            open(it, uri == null)
                        }
                        .onFailure {
                            library()
                            toast("Unable to open PDF. Check storage and password protection.")
                        }
                }
            }
        }
    }

    private fun open(b: Book, study: Boolean = b.prefs.getBoolean("study", false)) {
        settings.edit().putString("active", b.id).apply()
        b.prefs
            .edit()
            .putLong("opened", System.currentTimeMillis())
            .putBoolean("study", study)
            .apply()
        reader = Reader(this, b)
        workspace()
        reader!!.load()
    }

    private fun workspace() {
        val pdf = reader ?: return
        hideTools()
        root.removeAllViews()
        (pdf.parent as? ViewGroup)?.removeView(pdf)
        val b = pdf.book
        pdf.layoutMode(
            landscape && !b.prefs.getBoolean("study", false) && settings.getBoolean("spread", true)
        )
        if (!b.prefs.getBoolean("study", false)) {
            notebook = null
            root.addView(pdf, fill, fill)
            return
        }
        val pad = notebook ?: Notebook(this, b) { pdf.jump(it) }
        notebook = pad
        pad.penOnly = settings.getBoolean("pen", false)
        (pad.parent as? ViewGroup)?.removeView(pad)
        val notes = FrameLayout(this)
        notes.addView(pad, fill, fill)
        val top = row()
        top.addView(action("‹  Library") { library() })
        top.space()
        top.addView(action("Clip") { pdf.beginClip() })
        top.addView(action("Undo") { pad.step(false) })
        top.addView(action("Redo") { pad.step(true) })
        top.addView(
            action("Export") {
                startActivityForResult(
                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_TITLE, b.title + " - Notes.pdf")
                    },
                    13,
                )
            }
        )
        top.addView(action("Home") { pad.home() })
        top.background = shape(0xeefdfcf8.toInt(), 0)
        notes.addView(
            HorizontalScrollView(this).apply {
                isFillViewport = true
                addView(top)
            },
            FrameLayout.LayoutParams(fill, wrap, Gravity.TOP),
        )
        val pens =
            row().apply {
                background = shape(Color.WHITE, 30)
                elevation = dp(5).toFloat()
                setPadding(dp(6), dp(6), dp(6), dp(6))
            }
        fun palette() {
            pens.removeAllViews()
            pens.addView(
                action("Pen", !pad.erasing && pad.size < 5) {
                    pad.erasing = false
                    pad.size = 2.4f
                    pad.color = ink
                    palette()
                }
            )
            pens.addView(
                action("Highlight", !pad.erasing && pad.size > 5) {
                    pad.erasing = false
                    pad.size = 16f
                    pad.color = 0x77ffbc18
                    palette()
                }
            )
            pens.addView(
                action("Erase", pad.erasing) {
                    pad.erasing = true
                    palette()
                }
            )
            for (col in listOf(ink, green, 0xffbb5031.toInt())) {
                pens.addView(
                    action(if (col == pad.color && !pad.erasing) "◉" else "●") {
                            pad.erasing = false
                            pad.size = 2.4f
                            pad.color = col
                            palette()
                        }
                        .apply {
                            textSize = 23f
                            setTextColor(col)
                            contentDescription =
                                when (col) {
                                    green -> "Teal"
                                    ink -> "Black"
                                    else -> "Rust"
                                }
                        }
                )
            }
        }
        palette()
        notes.addView(
            pens,
            FrameLayout.LayoutParams(wrap, wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(18) },
        )
        val split = row(!landscape)
        split.isMotionEventSplittingEnabled = true
        root.addView(split, fill, fill)
        val left = landscape && !settings.getBoolean("right", false)
        val key = if (landscape) "wide" else "tall"
        val ratio = b.prefs.getFloat(key, if (landscape) .53f else .4f)
        fun params(w: Float) =
            if (landscape) LinearLayout.LayoutParams(0, fill, w)
            else LinearLayout.LayoutParams(fill, 0, w)
        val a = if (left) notes else pdf
        val z = if (left) pdf else notes
        split.addView(a, params(if (left) ratio else 1 - ratio))
        val divider = View(this).apply { setBackgroundColor(0xffd5dad6.toInt()) }
        split.addView(divider, if (landscape) dp(1) else fill, if (landscape) fill else dp(1))
        split.addView(z, params(if (left) 1 - ratio else ratio))
        val handle =
            label(if (landscape) "⋮" else "⋯", 22, muted).apply {
                background = shape(Color.WHITE, 18)
                elevation = dp(3).toFloat()
                gravity = Gravity.CENTER
            }
        root.addView(
            handle,
            FrameLayout.LayoutParams(dp(if (landscape) 24 else 48), dp(if (landscape) 48 else 24)),
        )
        divider.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            handle.x =
                split.left + (if (landscape) divider.left else split.width / 2) -
                    handle.layoutParams.width / 2f
            handle.y =
                split.top + (if (landscape) split.height / 2 else divider.top) -
                    handle.layoutParams.height / 2f
        }
        handle.setOnTouchListener { _, e ->
            val pos = IntArray(2)
            split.getLocationOnScreen(pos)
            val f =
                (if (landscape) (e.rawX - pos[0]) / split.width
                    else (e.rawY - pos[1]) / split.height)
                    .coerceIn(.35f, .65f)
            if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                a.layoutParams = params(f)
                z.layoutParams = params(1 - f)
            }
            if (e.actionMasked == MotionEvent.ACTION_UP)
                b.prefs.edit().putFloat(key, if (left) f else 1 - f).apply()
            true
        }
    }

    fun hideTools() {
        tools?.let { root.removeView(it) }
        tools = null
    }

    fun toggleTools() {
        if (tools != null) {
            hideTools()
            return
        }
        val pdf = reader ?: return
        val b = pdf.book
        val rail =
            row(true).apply {
                background = shape(Color.WHITE, 28)
                elevation = dp(7).toFloat()
                setPadding(dp(6), dp(6), dp(6), dp(6))
                gravity = Gravity.CENTER
            }
        tools = rail
        fun tool(name: String, go: () -> Unit) {
            rail.addView(
                action(name) {
                    hideTools()
                    go()
                },
                fill,
                dp(48),
            )
        }
        tool("Library") { library() }
        tool(if (notebook == null) "Study" else "Read") {
            b.prefs.edit().putBoolean("study", notebook == null).apply()
            pdf.cancelClip()
            workspace()
        }
        tool(if (pdf.page in b.marks) "★ Saved" else "☆ Save") {
            b.toggleMark()
            toast(if (pdf.page in b.marks) "Bookmark saved" else "Bookmark removed")
        }
        tool("Tools") { readingMenu(pdf) }
        tool("‹ Prev") { pdf.turn(-1) }
        tool(
            if (pdf.showingPair) "${pdf.page+1}–${pdf.page+2} / ${b.count}"
            else "${pdf.page+1} / ${b.count}"
        ) {
            prompt("Page number", (pdf.page + 1).toString(), true) { s ->
                val n = s.toIntOrNull()
                if (n != null && n in 1..b.count) pdf.jump(n - 1)
                else toast("Enter a page from 1 to ${b.count}")
            }
        }
        tool("Next ›") { pdf.turn(1) }
        root.addView(
            rail,
            FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER_VERTICAL or Gravity.END).apply {
                rightMargin = dp(14)
            },
        )
        rail.alpha = 0f
        rail.translationX = dp(8).toFloat()
        rail.animate().alpha(1f).translationX(0f).setDuration(160).start()
    }

    fun update() {
        if (tools != null) {
            hideTools()
            toggleTools()
        }
    }

    private fun readingMenu(pdf: Reader) {
        val b = pdf.book
        choose(
            "Reading tools",
            listOf(
                "Bookmarks",
                "History · Back",
                "History · Forward",
                if (pdf.trim) "Original margins" else "Auto crop margins",
                if (pdf.night) "Light page" else "Dark page",
                "Fit page",
                "Preferences",
            ),
        ) { n ->
            when (n) {
                0 -> {
                    val marks = b.marks
                    if (marks.isEmpty()) toast("No saved pages")
                    else choose("Bookmarks", marks.map { "Page ${it+1}" }) { pdf.jump(marks[it]) }
                }
                1,
                2 -> pdf.history(n == 2)
                3 -> {
                    pdf.trim = !pdf.trim
                    b.prefs.edit().putBoolean("trim", pdf.trim).apply()
                    pdf.load()
                }
                4 -> {
                    pdf.night = !pdf.night
                    b.prefs.edit().putBoolean("night", pdf.night).apply()
                    pdf.invalidate()
                }
                5 -> pdf.resetZoom()
                6 -> preferences()
            }
        }
    }
}
