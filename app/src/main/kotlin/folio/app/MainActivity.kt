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
    internal val readingThemes by lazy { ReadingThemes(settings) }
    private var refreshNotebook: (() -> Unit)? = null
    private var refreshThemePanel: (() -> Unit)? = null
    private val clock =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (readingThemes.enabled) syncTheme()
            }
        }

    override fun onStart() {
        super.onStart()
        registerReceiver(
            clock,
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
        )
        syncTheme()
    }

    override fun onStop() {
        unregisterReceiver(clock)
        super.onStop()
    }

    private fun matchReadingSurface() {
        val night = epub?.night == true || reader?.night == true
        root.setBackgroundColor(if (night) Color.rgb(25, 32, 31) else paper)
        val mask =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (night) 0 else mask, mask)
    }

    private fun syncTheme() {
        val book = epub?.book ?: reader?.book ?: return
        val theme = readingThemes.theme(book)
        val night = theme == 2
        if (epub?.theme == theme || reader?.night == night) return
        epub?.applyTheme(theme)
        reader?.let {
            it.night = night
            it.invalidate()
        }
        matchReadingSurface()
        updateFocusColors()
        refreshNotebook?.invoke()
        refreshThemePanel?.invoke()
        update()
    }

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var root: FrameLayout
    internal var readingFocus: ReadingFocus? = null
        private set

    private var reader: Reader? = null
    private var epub: EpubReader? = null
    private val reading
        get() = reader != null || epub != null

    var notebook: Notebook? = null
        private set

    private var tools: LinearLayout? = null
    private var scrubber: View? = null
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
            typeface =
                if (serif) Typeface.SERIF else Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun row(vertical: Boolean = false) =
        LinearLayout(this).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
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
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(applicationContext)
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
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                navigateBack()
            }
        }
        landscape = resources.configuration.orientation == 2
        val id = settings.getString("active", null)
        if (id != null && Book(this, id).file.exists()) open(Book(this, id)) else library()
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        landscape = c.orientation == 2
        if (reading) workspace() else library()
    }

    // API 33+ uses the dispatcher registered in onCreate. Older devices need this callback.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Legacy back on API 31 and 32")
    override fun onBackPressed() = navigateBack()

    private fun navigateBack() {
        when {
            epub?.clipping == true -> epub?.cancelClip()
            reader?.clipping == true -> reader?.cancelClip()
            tools != null -> hideTools()
            reading -> library()
            else -> finish()
        }
    }

    override fun onDestroy() {
        epub?.close()
        epub = null
        reader?.close()
        io.shutdown()
        super.onDestroy()
    }

    private val symbols by lazy { resources.getFont(R.font.lucide) }

    private fun TextView.prefix(symbol: Icon): TextView = apply {
        contentDescription = text
        text =
            android.text.SpannableString(symbol.glyph + "  " + text).apply {
                setSpan(android.text.style.TypefaceSpan(symbols), 0, 1, 0)
                setSpan(android.text.style.RelativeSizeSpan(1.2f), 0, 1, 0)
            }
    }

    private fun icon(symbol: Icon, name: String, active: Boolean = false, go: () -> Unit) =
        action(symbol.glyph, active, run = go).apply {
            typeface = symbols
            textSize = 21f
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
            contentDescription = name
            tooltipText = name
            isSelected = active
        }

    private fun glyph(symbol: Icon, color: Int = ink, size: Int = 20) =
        label(symbol.glyph, size, color).apply {
            typeface = symbols
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun item(
        title: String,
        symbol: Icon?,
        selected: Boolean = false,
        arrow: Boolean = false,
        go: () -> Unit,
    ) =
        row().apply {
            val color = if (selected) green else ink
            setPadding(dp(16), 0, dp(16), 0)
            background =
                android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x22156d60),
                    shape(if (selected) mint else Color.TRANSPARENT, 12),
                    shape(Color.WHITE, 12),
                )
            if (symbol != null) {
                addView(glyph(symbol, if (arrow) green else color))
                gap(16)
            }
            addView(
                label(title, 16, color).apply {
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, wrap, 1f),
            )
            if (arrow) addView(glyph(Icon.CHEVRON_RIGHT, muted, 15))
            isFocusable = true
            isSelected = selected
            setOnClickListener { go() }
        }

    private fun panel(title: String, body: LinearLayout.(Dialog) -> Unit): Dialog {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box =
            row(true).apply {
                background = shape(Color.WHITE, 24)
                setPadding(dp(26), dp(22), dp(26), dp(22))
                addView(
                    row().apply {
                        addView(
                            label(title, 31, ink, true).apply {
                                maxLines = 2
                                ellipsize = android.text.TextUtils.TruncateAt.END
                            },
                            LinearLayout.LayoutParams(0, wrap, 1f),
                        )
                        addView(icon(Icon.X, "Close") { dialog.dismiss() })
                    },
                    fill,
                    wrap,
                )
                gap(14)
                body(dialog)
            }
        dialog.setContentView(ScrollView(this).apply { addView(box, fill, wrap) })
        dialog.window!!.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            val onLeft =
                landscape &&
                    notebook != null &&
                    epub != null &&
                    !settings.getBoolean("right", false)
            setGravity((if (onLeft) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL)
            attributes =
                attributes.apply {
                    x = dp(28)
                    dimAmount = .16f
                }
            setLayout(minOf(dp(490), resources.displayMetrics.widthPixels - dp(56)), wrap)
            setWindowAnimations(R.style.FolioPanel)
        }
        dialog.show()
        return dialog
    }

    private fun choose(
        title: String,
        items: List<String>,
        icons: List<Icon> = emptyList(),
        select: (Int) -> Unit,
    ) {
        panel(title) { dialog ->
            items.forEachIndexed { n, name ->
                addView(
                    item(name, icons.getOrNull(n), arrow = true) {
                        dialog.dismiss()
                        select(n)
                    },
                    fill,
                    dp(60),
                )
            }
        }
    }

    private fun prompt(
        title: String,
        current: String = "",
        numeric: Boolean = false,
        done: (String) -> Unit,
    ) {
        panel(title) { dialog ->
            val edit =
                EditText(this@MainActivity).apply {
                    if (numeric) inputType = 2
                    setSingleLine()
                    setText(current)
                    setTextColor(ink)
                    background = shape(paper, 14)
                    setPadding(dp(16), 0, dp(16), 0)
                    selectAll()
                }
            addView(edit, fill, dp(56))
            gap(18)
            fun accept() {
                dialog.dismiss()
                done(edit.text.toString().trim())
            }
            addView(
                row().apply {
                    space()
                    addView(action("Cancel") { dialog.dismiss() })
                    addView(action("OK", primary = true) { accept() })
                },
                fill,
                wrap,
            )
            edit.setOnEditorActionListener { _, _, _ ->
                accept()
                true
            }
            edit.requestFocus()
            dialog.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )
        }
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
        epub?.close()
        epub = null
        reader?.close()
        reader = null
        readingFocus = null
        matchReadingSurface()
        notebook = null
        refreshNotebook = null
        hideTools()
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
                    "Finished" -> it.progressFraction >= 1f
                    else -> it.prefs.getString("collection", "") == filter
                }
            }
        val shell = row()
        root.addView(shell, fill, fill)
        fun brand() =
            row().apply {
                addView(
                    ImageView(this@MainActivity).apply { setImageResource(R.drawable.mark) },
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
                    setPadding(dp(24), dp(20), dp(24), dp(24))
                    setBackgroundColor(0xffedeee9.toInt())
                    addView(brand())
                    gap(28)
                    tabs.forEachIndexed { j, name ->
                        if (j == 4) {
                            gap(24)
                            addView(label("  COLLECTIONS", 12, muted))
                            gap(12)
                        }
                        val symbol =
                            listOf(Icon.LIBRARY, Icon.HEART, Icon.NOTEBOOK_PEN, Icon.CIRCLE_CHECK)
                                .getOrElse(j) { Icon.FOLDER }
                        addView(
                            item(name, symbol, name == filter) {
                                filter = name
                                library()
                            },
                            fill,
                            dp(50),
                        )
                        gap(5)
                    }
                }
            shell.addView(
                ScrollView(this).apply {
                    setBackgroundColor(0xffedeee9.toInt())
                    addView(side)
                },
                dp(280),
                fill,
            )
        }
        val content =
            row(true).apply {
                gravity = Gravity.TOP
                setPadding(
                    dp(if (landscape) 60 else 46),
                    dp(20),
                    dp(if (landscape) 60 else 46),
                    dp(36),
                )
            }
        shell.addView(
            ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(0, fill, 1f),
        )
        if (!landscape) {
            content.addView(
                row().apply {
                    addView(
                        icon(Icon.MENU, "Collections") {
                            choose("Collections", tabs) {
                                filter = tabs[it]
                                library()
                            }
                        }
                    )
                    gap(14)
                    addView(brand())
                    space()
                    addView(icon(Icon.SETTINGS, "Settings") { preferences() })
                },
                fill,
                wrap,
            )
            content.gap(26)
        }
        val header = row()
        header.addView(
            label(filter, 44, ink, true).apply { maxLines = 1 },
            LinearLayout.LayoutParams(0, wrap, 1f),
        )
        if (landscape) header.addView(icon(Icon.SETTINGS, "Settings") { preferences() })
        header.addView(
            icon(Icon.SEARCH, "Search") {
                prompt("Find a book") { q ->
                    val result = all.filter { it.title.contains(q, true) }
                    if (result.isEmpty()) toast("No matching titles")
                    else choose("Results", result.map { it.title }) { open(result[it]) }
                }
            }
        )

        header.gap(14)
        header.addView(
            action(if (importing) "Opening…" else "＋ Add book", primary = true) {
                if (!importing)
                    startActivityForResult(
                        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "*/*"
                            putExtra(
                                Intent.EXTRA_MIME_TYPES,
                                arrayOf(
                                    "application/pdf",
                                    "application/epub+zip",
                                    "application/octet-stream",
                                    "application/zip",
                                ),
                            )
                            addCategory(Intent.CATEGORY_OPENABLE)
                        },
                        12,
                    )
            }
        )
        content.addView(header, fill, wrap)
        content.gap(32)
        if (visible.isEmpty()) {
            content.gap(72)
            content.addView(
                row(true).apply {
                    gravity = Gravity.CENTER
                    addView(
                        ImageView(this@MainActivity).apply { setImageResource(R.drawable.mark) },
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
                                "Add a PDF or EPUB, or explore the guide with your notebook open."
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
        hero.addView(cover(latest), dp(165), dp(224))
        hero.gap(32)
        hero.addView(
            row(true).apply {
                addView(
                    label(
                        if (latest.epub) "E P U B      /      ${latest.count}  SECTIONS"
                        else "P D F      /      ${latest.count}  PAGES",
                        12,
                        muted,
                    )
                )
                gap(8)
                addView(label(latest.title, 33, ink, true).apply { maxLines = 2 })
                if (latest.author.isNotBlank())
                    addView(label(latest.author, 16, muted).apply { maxLines = 1 })
                gap(14)
                addView(
                    row().apply {
                        addView(progress(latest), dp(240), dp(4))
                        gap(16)
                        addView(
                            label(
                                "${latest.page+1} of ${latest.count}    ·    ${percent(latest)}%",
                                14,
                                muted,
                            )
                        )
                    }
                )
                gap(18)
                addView(
                    row().apply {
                        addView(
                            action("Resume", primary = true) { open(latest) }.prefix(Icon.BOOK_OPEN)
                        )
                        gap(8)
                        addView(
                            action("Study") { open(latest, true) }
                                .prefix(Icon.NOTEBOOK_PEN)
                                .apply { setTextColor(green) }
                        )
                        addView(icon(Icon.ELLIPSIS, "Book options") { organize(latest) })
                    }
                )
            },
            LinearLayout.LayoutParams(0, wrap, 1f),
        )
        content.addView(hero, fill, wrap)
        content.gap(32)
        content.addView(View(this).apply { setBackgroundColor(0xffdfe1db.toInt()) }, fill, dp(1))
        content.gap(22)
        val list = settings.getBoolean("list", false)
        val sort = settings.getInt("sort", 0)
        val sorts = listOf("Recently opened", "Title", "Reading progress")
        content.addView(
            row().apply {
                addView(label("All books", 21))
                gap(12)
                addView(label(visible.size.toString(), 16, muted))
                space()
                addView(
                    action(sorts[sort]) {
                        choose("Sort books", sorts) {
                            settings.edit().putInt("sort", it).apply()
                            library()
                        }
                    }
                )
                addView(glyph(Icon.CHEVRON_DOWN, muted, 15))
                gap(14)
                addView(
                    icon(Icon.LAYOUT_GRID, "Grid", !list) {
                        settings.edit().putBoolean("list", false).apply()
                        library()
                    }
                )
                gap(8)
                addView(
                    icon(Icon.LIST, "List", list) {
                        settings.edit().putBoolean("list", true).apply()
                        library()
                    }
                )
            },
            fill,
            wrap,
        )
        content.gap(30)
        val shelf =
            when (sort) {
                1 -> visible.sortedBy { it.title.lowercase() }
                2 -> visible.sortedByDescending { percent(it) }
                else -> visible
            }
        if (list) {
            shelf.forEach { book ->
                content.addView(
                    row().apply {
                        addView(cover(book), dp(66), dp(90))
                        gap(22)
                        addView(
                            row(true).apply {
                                addView(label(book.title, 21, ink, true))
                                gap(10)
                                addView(
                                    label(
                                        "${if(book.epub)"EPUB   ·   "+book.author else "Page ${book.page+1} of ${book.count}"}    ·    ${percent(book)}% read",
                                        14,
                                        muted,
                                    )
                                )
                            },
                            LinearLayout.LayoutParams(0, wrap, 1f),
                        )
                        addView(icon(Icon.ELLIPSIS, "Book options") { organize(book) })
                        setOnClickListener { open(book) }
                    },
                    fill,
                    dp(120),
                )
            }
            return
        }
        val cols = if (landscape) 5 else 4
        val width =
            (resources.configuration.screenWidthDp -
                (if (landscape) 400 else 92) -
                (cols - 1) * 32) / cols
        shelf.chunked(cols).forEach { group ->
            val cells = row().apply { gravity = Gravity.TOP }
            for (j in 0 until cols) {
                val cell =
                    row(true).apply {
                        gravity = Gravity.TOP
                        setPadding(0, 0, 0, dp(32))
                    }
                group.getOrNull(j)?.let { b ->
                    cell.addView(cover(b), fill, dp((width * 1.36f).toInt().coerceAtLeast(100)))
                    cell.gap(12)
                    cell.addView(progress(b), fill, dp(3))
                    cell.gap(9)
                    cell.addView(label(b.title, 16).apply { maxLines = 2 })
                    cell.gap(4)
                    cell.addView(
                        label(
                            if (b.epub) "EPUB   ·   ${percent(b)}% read" else "${percent(b)}% read",
                            14,
                            muted,
                        )
                    )
                    cell.setOnClickListener { open(b) }
                    cell.setOnLongClickListener {
                        organize(b)
                        true
                    }
                }
                if (j > 0) cells.gap(32)
                cells.addView(cell, LinearLayout.LayoutParams(0, wrap, 1f))
            }
            content.addView(cells, fill, wrap)
        }
    }

    private fun cover(b: Book) =
        ImageView(this).apply {
            background = shape(Color.WHITE, 5)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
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

    private fun percent(b: Book) = (100 * b.progressFraction).toInt()

    private fun progress(b: Book) =
        FrameLayout(this).apply {
            background = shape(0xffdedfd9.toInt(), 2)
            addView(View(this@MainActivity).apply { background = shape(green, 2) }, 0, fill)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                val bar = getChildAt(0)
                val amount = (width * b.progressFraction).toInt()
                if (bar.layoutParams.width != amount)
                    bar.layoutParams = FrameLayout.LayoutParams(amount, fill)
            }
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
                    panel("Delete book and notes?") { dialog ->
                        addView(
                            label(
                                "This deletes the imported copy and its entire notebook. The original file stays in Files.",
                                16,
                                muted,
                            )
                        )
                        gap(24)
                        addView(
                            row().apply {
                                space()
                                addView(action("Cancel") { dialog.dismiss() })
                                addView(
                                    action("Delete", primary = true) {
                                            dialog.dismiss()
                                            b.dir.deleteRecursively()
                                            deleteSharedPreferences(b.id)
                                            library()
                                        }
                                        .apply { background = shape(0xffa13727.toInt(), 24) }
                                )
                            },
                            fill,
                            wrap,
                        )
                    }
            }
        }
    }

    private fun LinearLayout.scheduleControls() {
        val times = readingThemes.schedule
        val format = android.text.format.DateFormat.getTimeFormat(this@MainActivity)
        fun time(minutes: Int) =
            format.format(
                java.util.Calendar.getInstance()
                    .apply { set(2000, 0, 1, minutes / 60, minutes % 60, 0) }
                    .time
            )
        removeAllViews()
        val choices = row().apply { background = shape(paper, 16) }
        fun choice(title: String, icon: Icon, minutes: Int, night: Boolean) {
            val button =
                action(time(minutes), selected = true) {
                        TimePickerDialog(
                                this@MainActivity,
                                { _, h, m ->
                                    val value = h * 60 + m
                                    if (value == minutes) return@TimePickerDialog
                                    if (
                                        value == (if (night) times.paperStart else times.nightStart)
                                    ) {
                                        toast("Choose different times for Night and Paper")
                                        return@TimePickerDialog
                                    }
                                    val updated =
                                        if (night) times.copy(nightStart = value)
                                        else times.copy(paperStart = value)
                                    readingThemes.configure(true, updated)
                                    scheduleControls()
                                    syncTheme()
                                },
                                minutes / 60,
                                minutes % 60,
                                android.text.format.DateFormat.is24HourFormat(this@MainActivity),
                            )
                            .apply {
                                setTitle("$title starts")
                                show()
                            }
                    }
                    .apply {
                        contentDescription = "Set $title time"
                        stateDescription = text
                        setPadding(0, 0, 0, 0)
                        textSize = 18f
                    }
            choices.addView(
                row(true).apply {
                    setPadding(dp(10), dp(12), dp(10), dp(10))
                    addView(
                        label(title, 14, muted).prefix(icon).apply { gravity = Gravity.CENTER },
                        fill,
                        wrap,
                    )
                    gap(8)
                    addView(button, fill, dp(48))
                },
                LinearLayout.LayoutParams(0, wrap, 1f),
            )
        }
        choice("Night", Icon.MOON, times.nightStart, true)
        choice("Paper", Icon.SUN, times.paperStart, false)
        addView(choices, fill, wrap)
        gap(10)
        addView(
            label(
                    "Uses local time for PDFs and EPUBs. Manual page colors last until the next switch.",
                    14,
                    muted,
                )
                .apply { setPadding(dp(12), 0, dp(12), 0) }
        )
        gap(10)
    }

    private fun preferences() {
        panel("Reading preferences") { dialog ->
            addView(label("TURN PAGES", 12, muted).apply { letterSpacing = .12f })
            gap(14)
            val group =
                row().apply {
                    background = shape(paper, 14)
                    setPadding(dp(3), dp(3), dp(3), dp(3))
                }
            val hint = label("", 15, muted)
            fun refresh(vertical: Boolean) {
                group.removeAllViews()
                listOf("Horizontal", "Vertical").forEachIndexed { i, name ->
                    val active = vertical == (i == 1)
                    group.addView(
                        action(name, active) {
                                settings.edit().putBoolean("vertical", i == 1).apply()
                                refresh(i == 1)
                            }
                            .apply {
                                isSelected = active
                                if (active) {
                                    background = shape(Color.WHITE, 12)
                                    elevation = dp(1).toFloat()
                                }
                            },
                        LinearLayout.LayoutParams(0, dp(48), 1f),
                    )
                }
                hint.text =
                    if (vertical) "Swipe up for the next page, down for the previous one."
                    else "Swipe left for the next page, right for the previous one."
            }
            refresh(settings.getBoolean("vertical", false))
            addView(group, fill, wrap)
            gap(18)
            addView(hint)
            gap(22)
            addView(View(this@MainActivity).apply { setBackgroundColor(mint) }, fill, dp(1))
            gap(10)
            fun option(
                key: String,
                name: String,
                symbol: Icon,
                change: (Boolean) -> Unit = { settings.edit().putBoolean(key, it).apply() },
            ) {
                val toggle =
                    Switch(this@MainActivity).apply {
                        isChecked = settings.getBoolean(key, key == "spread")
                        contentDescription = name
                        thumbDrawable = shape(Color.WHITE, 11).apply { setSize(dp(21), dp(21)) }
                        trackDrawable =
                            shape(green, 14).apply {
                                setSize(dp(46), dp(27))
                                setPadding(dp(3), dp(3), dp(3), dp(3))
                            }
                        switchMinWidth = dp(48)
                        splitTrack = false
                        thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                        trackTintList =
                            android.content.res.ColorStateList(
                                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                                intArrayOf(green, 0xffd5dad6.toInt()),
                            )
                        setOnCheckedChangeListener { _, v -> change(v) }
                    }
                addView(
                    item(name, symbol) { toggle.toggle() }.apply { addView(toggle) },
                    fill,
                    dp(64),
                )
            }
            val scheduleBox = row(true)
            option("scheduledNight", "Automatic night mode", Icon.MOON) { enabled ->
                readingThemes.configure(enabled)
                scheduleBox.visibility = if (enabled) View.VISIBLE else View.GONE
                syncTheme()
            }
            scheduleBox.visibility = if (readingThemes.enabled) View.VISIBLE else View.GONE
            scheduleBox.scheduleControls()
            addView(scheduleBox, fill, wrap)
            option("right", "Notebook on the right", Icon.HAND)
            option("pen", "Only draw with a stylus", Icon.PEN_LINE)
            option("spread", "Two-page landscape reading", Icon.BOOK_OPEN)
            dialog.setOnDismissListener {
                if (reading) {
                    workspace()
                    epub?.refresh()
                }
            }
        }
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
                if (!isDestroyed && !reading) {
                    result
                        .onSuccess {
                            filter = "Library"
                            open(it, uri == null)
                        }
                        .onFailure {
                            library()
                            toast(
                                if (it is EpubImportError) it.message.orEmpty()
                                else "Unable to open book. Check the file and available storage."
                            )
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
        if (b.epub) epub = EpubReader(this, b) else reader = Reader(this, b)
        workspace()
        reader?.load()
    }

    private fun workspace() {
        val pdf: View = reader ?: epub ?: return
        refreshNotebook = null
        matchReadingSurface()
        hideTools()
        root.removeAllViews()
        (pdf.parent as? ViewGroup)?.removeView(pdf)
        val b = reader?.book ?: epub!!.book
        reader?.layoutMode(
            landscape && !b.prefs.getBoolean("study", false) && settings.getBoolean("spread", true)
        )
        val pane = FrameLayout(this).apply { addView(pdf, fill, fill) }
        attachFocus(pane, b)
        if (!b.prefs.getBoolean("study", false)) {
            notebook = null
            root.addView(pane, fill, fill)
            return
        }
        val pad =
            notebook
                ?: Notebook(this, b) { key ->
                    reader?.jump(key)
                    b.prefs.getString("clip$key", null)?.let { epub?.go(Place.parse(it)) }
                }
        notebook = pad
        pad.penOnly = settings.getBoolean("pen", false)
        (pad.parent as? ViewGroup)?.removeView(pad)
        val notes = FrameLayout(this)
        notes.addView(pad, fill, fill)
        val top = row()
        top.setPadding(dp(24), dp(16), dp(24), 0)
        val notebookIcon = glyph(Icon.NOTEBOOK_PEN)
        val notebookTitle = label("Notebook", 17)
        val chevron = glyph(Icon.CHEVRON_DOWN, muted, 15)
        val undo = icon(Icon.UNDO_2, "Undo") { pad.step(false) }
        val redo = icon(Icon.REDO_2, "Redo") { pad.step(true) }
        val menu =
            row().apply {
                addView(notebookIcon)
                gap(18)
                addView(notebookTitle)
                gap(10)
                addView(chevron)
                minimumHeight = dp(48)
                isFocusable = true
                setOnClickListener {
                    choose(
                        "Notebook",
                        listOf("Library", "Home", "Export"),
                        listOf(Icon.LIBRARY, Icon.HOUSE, Icon.FILE_OUTPUT),
                    ) {
                        when (it) {
                            0 -> library()
                            1 -> pad.home()
                            2 ->
                                startActivityForResult(
                                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_TITLE, b.title + " - Notes.pdf")
                                    },
                                    13,
                                )
                        }
                    }
                }
            }
        top.addView(menu)
        top.space()
        top.addView(undo)
        top.addView(redo)
        notes.addView(
            HorizontalScrollView(this).apply {
                isFillViewport = true
                addView(top)
            },
            FrameLayout.LayoutParams(fill, wrap, Gravity.TOP),
        )
        val pens =
            row().apply {
                elevation = dp(5).toFloat()
                setPadding(dp(6), dp(6), dp(6), dp(6))
            }
        var collapsed = false
        fun penIcon(symbol: Icon, name: String, active: Boolean = false, go: () -> Unit) =
            icon(symbol, name, active, go).apply {
                setTextColor(pad.colors.stroke(if (active) green else ink))
                if (active) background = shape(pad.colors.selected, 25)
            }
        fun palette() {
            pens.background = shape(pad.colors.surface, 30)
            pens.removeAllViews()
            if (collapsed) {
                pens.addView(
                    penIcon(Icon.PEN_TOOL, "Show palette", true) {
                        collapsed = false
                        palette()
                    }
                )
                return
            }
            pens.addView(
                penIcon(Icon.PEN_TOOL, "Pen", !pad.erasing && pad.size < 5) {
                    pad.erasing = false
                    pad.size = 2.4f
                    pad.color = ink
                    palette()
                }
            )
            pens.addView(
                penIcon(Icon.HIGHLIGHTER, "Highlight", !pad.erasing && pad.size > 5) {
                    pad.erasing = false
                    pad.size = 16f
                    pad.color = 0x77ffbc18
                    palette()
                }
            )
            pens.addView(
                penIcon(Icon.ERASER, "Erase", pad.erasing) {
                    pad.erasing = true
                    palette()
                }
            )
            pens.addView(penIcon(Icon.LASSO, "Clip") { reader?.beginClip() ?: epub?.beginClip() })
            pens.gap(8)
            pens.addView(View(this).apply { setBackgroundColor(pad.colors.border) }, dp(1), dp(25))
            pens.gap(8)
            for (col in listOf(ink, green, NotebookColors.RUST)) {
                val swatch = pad.colors.stroke(col)
                val selected = !pad.erasing && col == pad.color
                val name =
                    when (col) {
                        green -> "Teal"
                        ink -> if (pad.colors.night) "White" else "Black"
                        else -> "Rust"
                    }
                pens.addView(
                    FrameLayout(this).apply {
                        isSelected = selected
                        isFocusable = true
                        contentDescription = name
                        tooltipText = name
                        addView(
                            View(this@MainActivity).apply { background = shape(swatch, 12) },
                            FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER),
                        )
                        if (selected)
                            addView(
                                View(this@MainActivity).apply {
                                    background =
                                        shape(Color.TRANSPARENT, 16).apply {
                                            setStroke(dp(2), swatch)
                                        }
                                },
                                FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER),
                            )
                        setOnClickListener {
                            pad.erasing = false
                            pad.size = 2.4f
                            pad.color = col
                            palette()
                        }
                    },
                    dp(48),
                    dp(48),
                )
            }
            pens.addView(
                penIcon(Icon.CHEVRON_DOWN, "Collapse palette") {
                    collapsed = true
                    palette()
                }
            )
        }
        notes.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(dp(10), dp(8), dp(10), dp(12))
                addView(pens)
            },
            FrameLayout.LayoutParams(wrap, wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(6) },
        )
        val split = row(!landscape).apply { clipChildren = true }
        split.isMotionEventSplittingEnabled = true
        root.addView(split, fill, fill)
        val left = landscape && !settings.getBoolean("right", false)
        val key = if (landscape) "wide" else "tall"
        val ratio = b.prefs.getFloat(key, if (landscape) .53f else .4f)
        fun params(w: Float) =
            if (landscape) LinearLayout.LayoutParams(0, fill, w)
            else LinearLayout.LayoutParams(fill, 0, w)
        val a = if (left) notes else pane
        val z = if (left) pane else notes
        split.addView(a, params(if (left) ratio else 1 - ratio))
        val divider = View(this).apply { setBackgroundColor(0xffd5dad6.toInt()) }
        split.addView(divider, if (landscape) dp(1) else fill, if (landscape) fill else dp(1))
        split.addView(z, params(if (left) 1 - ratio else ratio))
        val handle =
            glyph(if (landscape) Icon.GRIP_VERTICAL else Icon.GRIP_HORIZONTAL, muted, 16).apply {
                background = shape(Color.WHITE, 18)
                elevation = dp(3).toFloat()
                gravity = Gravity.CENTER
            }
        root.addView(
            handle,
            FrameLayout.LayoutParams(dp(if (landscape) 24 else 48), dp(if (landscape) 48 else 24)),
        )
        fun applyNotebookColors() {
            val colors =
                epub?.let { NotebookColors(Color.parseColor(it.color), it.night) }
                    ?: if (reader?.night == true) NotebookColors(Color.rgb(25, 32, 31), true)
                    else NotebookColors.print
            pad.colors = colors
            for (control in listOf(notebookIcon, notebookTitle, undo, redo)) {
                control.setTextColor(colors.stroke(ink))
            }
            chevron.setTextColor(colors.secondary)
            divider.setBackgroundColor(colors.border)
            handle.background = shape(colors.surface, 18)
            handle.setTextColor(colors.secondary)
            palette()
        }
        refreshNotebook = ::applyNotebookColors
        applyNotebookColors()
        divider.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            handle.x =
                (if (landscape) divider.left else split.width / 2) - handle.layoutParams.width / 2f
            handle.y =
                (if (landscape) split.height / 2 else divider.top) - handle.layoutParams.height / 2f
        }
        handle.setOnTouchListener { _, e ->
            val pos = IntArray(2)
            split.getLocationOnScreen(pos)
            val f =
                (if (landscape) (e.rawX - pos[0]) / split.width
                    else (e.rawY - pos[1]) / split.height)
                    .coerceIn(.35f, .65f)
            if (e.actionMasked == MotionEvent.ACTION_DOWN) hideTools()
            if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                a.layoutParams = params(f)
                z.layoutParams = params(1 - f)
            }
            if (e.actionMasked == MotionEvent.ACTION_UP)
                b.prefs.edit().putFloat(key, if (left) f else 1 - f).apply()
            true
        }
    }

    private fun updateFocusColors() {
        val night = reader?.night == true || epub?.night == true
        readingFocus?.colors(
            epub?.let { Color.parseColor(it.color) } ?: if (night) Color.rgb(24, 30, 29) else paper,
            night,
        )
    }

    private fun attachFocus(pane: FrameLayout, book: Book) {
        readingFocus?.let { (it.parent as? ViewGroup)?.removeView(it) }
        val mode = FocusMode.forBook(book)
        readingFocus = if (mode == FocusMode.OFF) null else ReadingFocus(this, book, mode)
        readingFocus?.let {
            pane.addView(it, fill, fill)
            updateFocusColors()
            if (mode.geometry != null) it.post { if (readingFocus === it) epub?.recomputeFocus() }
        }
    }

    internal fun setFocusMode(mode: FocusMode) {
        val view: View = reader ?: epub ?: return
        val b = reader?.book ?: epub!!.book
        b.prefs.edit().putString("focus", mode.name).apply()
        attachFocus(view.parent as FrameLayout, b)
    }

    private fun LinearLayout.stepper(
        book: Book,
        key: String,
        name: String,
        default: Int,
        min: Int,
        max: Int,
        step: Int,
        suffix: String,
        onChange: () -> Unit,
    ) {
        val prefs = book.prefs
        val value = label("", 16, green).apply { gravity = Gravity.CENTER }
        fun adjust(delta: Int) {
            val old = prefs.getInt(key, default)
            val n = (old + delta).coerceIn(min, max)
            value.text = if (key == "wordSpace" && n == 0) "Normal" else "$n$suffix"
            if (n != old) {
                prefs.edit().putInt(key, n).apply()
                onChange()
            }
        }
        adjust(0)
        addView(
            row().apply {
                addView(label(name))
                space()
                addView(
                    action("−") { adjust(-step) }.apply { contentDescription = "Decrease $name" }
                )
                addView(value, dp(82), dp(48))
                addView(
                    action("+") { adjust(step) }.apply { contentDescription = "Increase $name" }
                )
            },
            fill,
            dp(52),
        )
    }

    private fun focusPanel(book: Book) {
        val active = FocusMode.forBook(book)
        panel("Reading focus") { dialog ->
            fun section(text: String) {
                gap(8)
                addView(label(text, 12, muted).apply { letterSpacing = .1f })
                gap(6)
            }
            fun setting(
                key: String,
                name: String,
                default: Int,
                min: Int,
                max: Int,
                step: Int,
                suffix: String,
            ) {
                stepper(book, key, name, default, min, max, step, " $suffix") {
                    if (
                        (key == "windowHeight" && active == FocusMode.WINDOW) ||
                            (key == "pace" && active in listOf(FocusMode.SOFT, FocusMode.ERASE)) ||
                            (key == "practiceRate" && active == FocusMode.PRACTICE)
                    )
                        setFocusMode(active)
                }
            }
            fun entry(mode: FocusMode) {
                val chosen = mode == active
                addView(
                    row().apply {
                        isSelected = chosen
                        isFocusable = true
                        contentDescription = mode.title
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        background =
                            android.graphics.drawable.RippleDrawable(
                                android.content.res.ColorStateList.valueOf(0x22156d60),
                                shape(if (chosen) mint else Color.TRANSPARENT, 14),
                                shape(Color.WHITE, 14),
                            )
                        addView(
                            row(true).apply {
                                addView(label(mode.title, 16, if (chosen) green else ink))
                                gap(3)
                                addView(label(mode.description, 14, muted))
                            },
                            LinearLayout.LayoutParams(0, wrap, 1f),
                        )
                        if (chosen) addView(glyph(Icon.CHECK, green))
                        setOnClickListener {
                            dialog.dismiss()
                            setFocusMode(mode)
                        }
                    },
                    fill,
                    wrap,
                )
            }
            entry(FocusMode.OFF)
            section("GUIDES")
            entry(FocusMode.RULER)
            entry(FocusMode.WINDOW)
            setting("windowHeight", "Window height", 96, 32, 224, 16, "dp")
            if (book.epub) {
                section("AT YOUR PACE")
                entry(FocusMode.PARAGRAPH)
                entry(FocusMode.TRAIL)
                section("TIMED FADING")
                setting("pace", "Speed", 160, 40, 400, 10, "wpm")
                entry(FocusMode.SOFT)
                entry(FocusMode.ERASE)
                section("PRACTICE  ·  EXPERIMENTAL")
                setting("practiceRate", "Practice speed", 160, 40, 400, 10, "wpm")
                entry(FocusMode.PRACTICE)
            }
        }
    }

    private fun showScrubber(pdf: Reader) {
        val count = pdf.book.count
        if (count < 2) return
        val pane = pdf.parent as? FrameLayout ?: return
        val bar = PageScrubber(this, pdf.page, count, pdf.night) { pdf.jump(it) }
        scrubber = bar
        pane.addView(bar, FrameLayout.LayoutParams(fill, dp(48), Gravity.BOTTOM))
        bar.alpha = 0f
        bar.translationY = dp(6).toFloat()
        bar.animate().alpha(1f).translationY(0f).setDuration(160).start()
    }

    fun hideTools() {
        scrubber?.let { (it.parent as? ViewGroup)?.removeView(it) }
        scrubber = null
        tools?.let { root.removeView(it) }
        tools = null
    }

    fun toggleTools() {
        readingFocus?.pause()
        if (tools != null) {
            hideTools()
            return
        }
        epub?.let {
            epubTools(it)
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
        showScrubber(pdf)
        fun tool(symbol: Icon, name: String, active: Boolean = false, go: () -> Unit) {
            rail.addView(
                icon(symbol, name, active) {
                    hideTools()
                    go()
                },
                dp(48),
                dp(48),
            )
        }
        fun rule() {
            rail.gap(5)
            rail.addView(View(this).apply { setBackgroundColor(0xffd5dad6.toInt()) }, dp(34), dp(1))
            rail.gap(5)
        }
        tool(Icon.LIBRARY, "Library") { library() }
        pdf.back.lastOrNull()?.let { previous ->
            rail.addView(
                icon(Icon.UNDO_2, "Return to page ${previous+1}") { pdf.history(false) },
                dp(48),
                dp(48),
            )
        }
        tool(Icon.LIST, "Bookmarks") {
            val marks = b.marks
            if (marks.isEmpty()) toast("No saved pages")
            else choose("Bookmarks", marks.map { "Page ${it+1}" }) { pdf.jump(marks[it]) }
        }
        val saved = pdf.page in b.marks
        tool(
            if (saved) Icon.BOOKMARK_CHECK else Icon.BOOKMARK,
            if (saved) "Remove bookmark" else "Save bookmark",
            saved,
        ) {
            b.toggleMark()
            toast(if (pdf.page in b.marks) "Bookmark saved" else "Bookmark removed")
        }
        rule()
        tool(Icon.COLUMNS_2, if (notebook == null) "Study" else "Read", notebook != null) {
            b.prefs.edit().putBoolean("study", notebook == null).apply()
            pdf.cancelClip()
            workspace()
        }
        tool(Icon.SCAN, "Reading focus", readingFocus != null) { focusPanel(b) }
        tool(Icon.SLIDERS_HORIZONTAL, "Tools") { readingMenu(pdf) }
        rule()
        tool(Icon.CHEVRON_LEFT, "Previous page") { pdf.turn(-1) }
        rail.addView(
            action("${pdf.page+1}") {
                    hideTools()
                    prompt("Page number", (pdf.page + 1).toString(), true) { s ->
                        val n = s.toIntOrNull()
                        if (n != null && n in 1..b.count) pdf.jump(n - 1)
                        else toast("Enter a page from 1 to ${b.count}")
                    }
                }
                .apply {
                    contentDescription = "Page ${pdf.page+1} of ${b.count}"
                    tooltipText = "Go to page"
                    setPadding(0, 0, 0, 0)
                    textSize = 14f
                },
            dp(48),
            dp(48),
        )
        tool(Icon.CHEVRON_RIGHT, "Next page") { pdf.turn(1) }
        attachRail(rail)
    }

    private fun attachRail(rail: LinearLayout) {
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

    private fun epubTools(view: EpubReader) {
        val b = view.book
        val rail =
            row(true).apply {
                background = shape(Color.WHITE, 28)
                elevation = dp(7).toFloat()
                setPadding(dp(6), dp(6), dp(6), dp(6))
                gravity = Gravity.CENTER
            }
        tools = rail
        fun tool(symbol: Icon, name: String, active: Boolean = false, go: () -> Unit) {
            rail.addView(
                icon(symbol, name, active) {
                    hideTools()
                    go()
                },
                dp(48),
                dp(48),
            )
        }
        tool(Icon.LIBRARY, "Library") { library() }
        if (view.history.isNotEmpty())
            tool(Icon.UNDO_2, "Return to passage") {
                view.go(view.history.removeLast(), remember = false)
            }
        tool(Icon.LIST, "Contents") {
            val entries = view.contents
            choose("Contents", entries.map { it.title }) {
                val link = entries[it]
                view.go(Place(link.index), link.fragment)
            }
        }
        tool(Icon.SEARCH, "Search book") {
            prompt("Search book") { query ->
                if (query.isNotBlank()) {
                    toast("Searching this book…")
                    view.search(query) { hits ->
                        if (hits.isEmpty()) toast("No matches")
                        else
                            choose("Search results", hits.map { it.first }) {
                                view.go(hits[it].second, match = query.length)
                            }
                    }
                }
            }
        }
        tool(
            if (view.marked) Icon.BOOKMARK_CHECK else Icon.BOOKMARK,
            if (view.marked) "Remove bookmark" else "Save bookmark",
            view.marked,
        ) {
            view.toggleMark()
        }
        tool(Icon.COLUMNS_2, if (notebook == null) "Study" else "Read", notebook != null) {
            b.prefs.edit().putBoolean("study", notebook == null).apply()
            workspace()
        }
        tool(Icon.SCAN, "Reading focus", readingFocus != null) { focusPanel(b) }
        tool(Icon.SLIDERS_HORIZONTAL, "Reading appearance") { appearance(view) }
        tool(Icon.CHEVRON_LEFT, "Previous page") { view.turn(-1) }
        tool(Icon.CHEVRON_RIGHT, "Next page") { view.turn(1) }
        val bar =
            PageScrubber(this, (b.progressFraction * 100).toInt(), 101, view.night, true) {
                view.seek(it)
            }
        bar.contentDescription = "Browse book"
        scrubber = bar
        (view.parent as? FrameLayout)?.addView(
            bar,
            FrameLayout.LayoutParams(fill, dp(48), Gravity.BOTTOM),
        )
        attachRail(rail)
    }

    private fun appearance(view: EpubReader) {
        val prefs = view.book.prefs
        panel("Reading appearance") { dialog ->
            fun options(key: String, labels: List<String>, default: Int = 0) {
                val group =
                    row().apply {
                        background = shape(paper, 14)
                        setPadding(dp(3), dp(3), dp(3), dp(3))
                    }
                fun draw() {
                    group.removeAllViews()
                    labels.forEachIndexed { i, name ->
                        val active =
                            if (key == "theme") view.theme == i else prefs.getInt(key, default) == i
                        group.addView(
                            action(name, active) {
                                    if (key == "theme") {
                                        readingThemes.select(view.book, i)
                                        syncTheme()
                                    } else {
                                        prefs.edit().putInt(key, i).apply()
                                        draw()
                                        view.refresh()
                                    }
                                }
                                .apply {
                                    isSelected = active
                                    setPadding(0, 0, 0, 0)
                                    if (active) {
                                        background = shape(Color.WHITE, 12)
                                        elevation = dp(1).toFloat()
                                    }
                                },
                            LinearLayout.LayoutParams(0, dp(48), 1f),
                        )
                    }
                }
                if (key == "theme") {
                    refreshThemePanel = ::draw
                    dialog.setOnDismissListener { refreshThemePanel = null }
                }
                draw()
                addView(group, fill, wrap)
                gap(16)
            }
            options("face", EpubReader.faces.map { it.first }, EpubReader.DEFAULT_FACE)
            options("theme", listOf("Paper", "Sepia", "Night", "White"))
            if (readingThemes.enabled) {
                addView(label("Manual colors last until the next scheduled switch.", 14, muted))
                gap(12)
            }
            fun setting(
                key: String,
                name: String,
                default: Int,
                min: Int,
                max: Int,
                step: Int,
                suffix: String,
            ) {
                stepper(view.book, key, name, default, min, max, step, suffix, view::reflow)
            }
            setting("size", "Font size", 21, 14, 40, 1, "")
            setting("leading", "Line spacing", 155, 115, 215, 10, "%")
            setting("wordSpace", "Word spacing", 0, 0, 50, 5, "%")
            setting("measure", "Line length", 100, 55, 100, 5, "%")
            setting("margin", "Margins", 38, 14, 94, 8, "")
            gap(12)
            addView(
                item("Highlights", Icon.HIGHLIGHTER, arrow = true) {
                    val notes = view.highlights.toList()
                    if (notes.isEmpty()) toast("Select text in the book and choose Highlight")
                    else {
                        dialog.dismiss()
                        choose("Highlights", notes.map { it.excerpt }) { index ->
                            val note = notes[index]
                            choose(note.excerpt, listOf("Open passage", "Remove highlight")) {
                                if (it == 0) view.go(note.place) else view.removeHighlight(note)
                            }
                        }
                    }
                },
                fill,
                dp(56),
            )
            addView(
                item("Bookmarks", Icon.BOOKMARK, arrow = true) {
                    val marks = view.marks
                    if (marks.isEmpty()) toast("No saved passages")
                    else {
                        dialog.dismiss()
                        choose(
                            "Bookmarks",
                            marks.map {
                                "Section ${it.chapter+1}   ·   ${prefs.getString("excerpt$it","Saved passage")}"
                            },
                        ) {
                            view.go(marks[it])
                        }
                    }
                },
                fill,
                dp(56),
            )
            addView(
                item("Reading preferences", Icon.SETTINGS, arrow = true) {
                    dialog.dismiss()
                    preferences()
                },
                fill,
                dp(56),
            )
        }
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
            listOf(
                Icon.BOOKMARK,
                Icon.ARROW_LEFT,
                Icon.ARROW_RIGHT,
                Icon.SCAN,
                if (pdf.night) Icon.SUN else Icon.MOON,
                Icon.MAXIMIZE,
                Icon.SETTINGS,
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
                    readingThemes.select(b, if (pdf.night) 0 else 2)
                    syncTheme()
                    if (readingThemes.enabled)
                        toast("Page color changed until the next scheduled switch")
                }
                5 -> pdf.resetZoom()
                6 -> preferences()
            }
        }
    }
}
