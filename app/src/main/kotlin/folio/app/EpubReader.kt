package folio.app

import android.graphics.*
import android.view.*
import android.webkit.*
import android.widget.*
import folio.reading.*
import java.util.concurrent.Executors
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

internal data class HighlightedPassage(val place: Place, val finish: Int, val excerpt: String) {
    fun encode() =
        JSONArray().put(place.chapter).put(place.offset).put(finish).put(excerpt).toString()

    companion object {
        fun decode(s: String) =
            JSONArray(s).let {
                HighlightedPassage(Place(it.getInt(0), it.getInt(1)), it.getInt(2), it.getString(3))
            }
    }
}

internal data class Place(val chapter: Int, val offset: Int = 0) {
    override fun toString() = "$chapter:$offset"

    companion object {
        fun parse(value: String) =
            Place(value.substringBefore(':').toInt(), value.substringAfter(':').toInt())
    }
}

@android.annotation.SuppressLint("SetJavaScriptEnabled")
internal class EpubReader(val host: MainActivity, val book: Book) : FrameLayout(host) {
    private val worker = Executors.newSingleThreadExecutor()
    private val searchWorker = Executors.newSingleThreadExecutor()
    private var searchTask: java.util.concurrent.Future<*>? = null
    private val source = lazy { Epub(book.file) }
    private val prefs = book.prefs
    private val d = resources.displayMetrics.density
    private val css = context.assets.open("epub.css").bufferedReader().use { it.readText() }
    private val paginate = context.assets.open("paginate.js").bufferedReader().use { it.readText() }
    private val browser: WebView =
        object : WebView(context) {
            override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? {
                val highlightId = View.generateViewId()
                val wrapped =
                    object : ActionMode.Callback2() {
                        private fun add(menu: Menu) {
                            if (menu.findItem(highlightId) == null)
                                menu
                                    .add(0, highlightId, 0, "Highlight")
                                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                        }

                        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                            if (!callback.onCreateActionMode(mode, menu)) return false
                            selecting = true
                            host.readingFocus?.suspendOverlay(true)
                            add(menu)
                            return true
                        }

                        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                            callback.onPrepareActionMode(mode, menu)
                            add(menu)
                            return true
                        }

                        override fun onActionItemClicked(
                            mode: ActionMode,
                            item: MenuItem,
                        ): Boolean {
                            if (item.itemId != highlightId)
                                return callback.onActionItemClicked(mode, item)
                            highlightSelection(mode)
                            return true
                        }

                        override fun onDestroyActionMode(mode: ActionMode) {
                            selecting = false
                            host.readingFocus?.suspendOverlay(false)
                            callback.onDestroyActionMode(mode)
                        }

                        override fun onGetContentRect(mode: ActionMode, view: View, out: Rect) {
                            if (callback is ActionMode.Callback2)
                                callback.onGetContentRect(mode, view, out)
                            else super.onGetContentRect(mode, view, out)
                        }
                    }
                return super.startActionMode(wrapped, type)
            }
        }
    private val footer = TextView(context)
    private val header = TextView(context)
    @Volatile private var generation = 0
    private var chapterText = ""
    @Volatile private var figures = emptyMap<String, Illustration>()
    private var tapToken = 0
    private var selecting = false
    private var loaded = false
    @Volatile private var closed = false
    private var start = 0
    private var end = 0
    private var current = 0
    private var pages = 1
    private var anchor = Place(book.page, prefs.getInt("offset", 0))
    private var pending = JSONObject()
    private var title = ""
    private var rtl = false
    var contents: List<ChapterLink> = emptyList()
        private set

    val history = ArrayDeque<Place>()
    var theme = host.readingThemes.theme(book)
        private set

    val color
        get() = themes[theme][0]

    val night
        get() = theme == 2

    val chapter
        get() = anchor.chapter

    val marks
        get() =
            prefs
                .getStringSet("locations", emptySet())
                .orEmpty()
                .map { Place.parse(it) }
                .sortedWith(compareBy({ it.chapter }, { it.offset }))

    private fun here(mark: Place) =
        mark.chapter == chapter && mark.offset >= start && mark.offset < max(start + 1, end)

    val marked
        get() = marks.any(::here)

    var clipping = false
        private set

    private val clip = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var x0 = 0f
    private var y0 = 0f
    private var swiping = false

    companion object {
        val themes =
            listOf(
                listOf("#fffefa", "#252b29", "#126b5f", "#edf2ef"),
                listOf("#f5ead3", "#3c3024", "#81522d", "#e9dcc0"),
                listOf("#19201f", "#e1e6de", "#87cfbd", "#252e2c"),
                listOf("#ffffff", "#141918", "#126b5f", "#f0f3f2"),
            )
        // The first three indices are stored in existing per-book preferences.
        val faces =
            listOf(
                "Serif" to "serif",
                "Sans" to "sans-serif",
                "Mono" to "monospace",
                "Libron" to "Libron, serif",
            )
        const val DEFAULT_FACE = 3
        private val fonts =
            listOf("Regular", "Bold", "Italic", "BoldItalic").associate {
                "https://folio.invalid/fonts/Libron-$it.woff2" to "fonts/Libron-$it.woff2"
            }
    }

    private fun dp(value: Int) = (value * d).roundToInt()

    init {
        browser.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            setSupportZoom(false)
            textZoom = 100
        }
        browser.apply {
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            webViewClient =
                object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? {
                        if (request.isForMainFrame && request.url.scheme == "data") return null
                        val url = request.url
                        fonts[url.toString()]?.let { asset ->
                            return WebResourceResponse(
                                "font/woff2",
                                null,
                                context.assets.open(asset),
                            )
                        }
                        figures[url.toString()]?.let {
                            return WebResourceResponse(it.mime, null, it.bytes.inputStream())
                        }
                        if (
                            url.scheme == "https" &&
                                url.host == "folio.invalid" &&
                                url.pathSegments.firstOrNull() == "image"
                        ) {
                            val path = url.pathSegments.getOrNull(1)
                            if (path != null)
                                source.value.image(path)?.let {
                                    return WebResourceResponse(
                                        it.mime,
                                        null,
                                        it.bytes.inputStream(),
                                    )
                                }
                        }
                        return WebResourceResponse("text/plain", "utf-8", null)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        tapToken++
                        val url = request.url
                        if (url.host == "folio.invalid" && url.pathSegments.firstOrNull() == "go") {
                            url.lastPathSegment?.toIntOrNull()?.let {
                                go(Place(it), url.fragment.orEmpty())
                            }
                        }
                        return true
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (closed || url != base()) return
                        loaded = true
                        updatePalette()
                        layoutPage(pending)
                    }
                }
        }
        addView(
            browser,
            LayoutParams(-1, -1).apply {
                topMargin = dp(42)
                bottomMargin = dp(44)
            },
        )
        for (label in listOf(header, footer)) {
            label.gravity = Gravity.CENTER
            label.textSize = 12f
            label.letterSpacing = .04f
            label.setSingleLine()
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            label.setPadding(dp(32), 0, dp(32), 0)
            addView(
                label,
                LayoutParams(-1, dp(40), if (label == header) Gravity.TOP else Gravity.BOTTOM),
            )
        }
        browser.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (loaded && (r - l != or - ol || b - t != ob - ot)) {
                removeCallbacks(resize)
                postDelayed(resize, 100)
            }
        }
        refresh()
    }

    private val resize = Runnable {
        if (loaded) layoutPage(JSONObject().put("offset", anchor.offset))
    }

    private fun base() = "https://folio.invalid/chapter/$generation/"

    fun applyTheme(value: Int) {
        theme = value
        updatePalette()
    }

    // Only change colors. Keep the current chapter, selection and pagination intact.
    private fun updatePalette() {
        val colors = themes[theme]
        val bg = Color.parseColor(color)
        setBackgroundColor(bg)
        browser.setBackgroundColor(bg)
        for (label in listOf(header, footer)) label.setTextColor(Color.parseColor(colors[1])).also {
            label.alpha = .73f
        }
        if (loaded) {
            val script =
                listOf("paper", "ink", "accent", "soft")
                    .mapIndexed { i, name ->
                        "document.documentElement.style.setProperty('--$name','${colors[i]}')"
                    }
                    .joinToString(";")
            browser.evaluateJavascript(script, null)
        }
    }

    fun refresh() = load(anchor)

    fun recomputeFocus() {
        if (loaded) layoutPage(JSONObject().put("offset", anchor.offset))
    }

    fun reflow() {
        if (loaded) recomputeFocus() else refresh()
    }

    private fun layoutStyles(): String {
        val size = prefs.getInt("size", 21)
        val leading = prefs.getInt("leading", 155) / 100.0
        val margin = prefs.getInt("margin", 38)
        val measure = prefs.getInt("measure", 100) / 100.0
        val spacing = prefs.getInt("wordSpace", 0) / 100.0
        return "for(const [k,v] of Object.entries({size:'${size}px',leading:'$leading',margin:'${margin}px',measure:'$measure',words:'${spacing}em'})) document.documentElement.style.setProperty('--'+k,v);"
    }

    private fun load(place: Place, fragment: String = "", last: Boolean = false, match: Int = 0) {
        removeCallbacks(resize)
        val id = ++generation
        loaded = false
        host.readingFocus?.clearPage()
        anchor = place
        val colors = themes[theme]
        updatePalette()
        pending =
            JSONObject().put("offset", place.offset).put("fragment", fragment).put("match", match)
        if (last) pending.put("page", Int.MAX_VALUE)
        val size = prefs.getInt("size", 21)
        val leading = prefs.getInt("leading", 155) / 100.0
        val margin = prefs.getInt("margin", 38)
        val face = faces[prefs.getInt("face", DEFAULT_FACE)].second
        val spread = host.settings.getBoolean("spread", true)
        worker.execute {
            if (closed || id != generation) return@execute
            try {
                val epub = source.value
                val part = epub.chapter(place.chapter)
                val style =
                    "--paper:${colors[0]};--ink:${colors[1]};--accent:${colors[2]};--soft:${colors[3]};--face:$face;--size:${size}px;--leading:$leading;--margin:${margin}px"
                val html =
                    """<!doctype html><html lang="${epub.language}" style="$style"><head>
                <meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src https://folio.invalid; font-src https://folio.invalid/fonts/; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
                <style>$css</style></head><body class="${if(part.imageOnly)"plate" else if(spread)"spread" else ""}"><div id="folio-page"><article id="folio-text"><div dir="${if(epub.rtl)"rtl" else "auto"}">${part.html}</div></article></div></body></html>"""
                post {
                    if (id != generation || closed) return@post
                    rtl = epub.rtl
                    title = part.heading
                    chapterText = part.text
                    figures =
                        part.diagrams
                            .mapIndexed { i, image ->
                                "https://folio.invalid/figure/${place.chapter}/$i" to image
                            }
                            .toMap()
                    contents = epub.contents
                    header.text = title
                    browser.alpha = 0f
                    browser.loadDataWithBaseURL(base(), html, "text/html", "UTF-8", null)
                }
            } catch (_: Exception) {
                post {
                    if (id == generation) {
                        header.text = "Section ${place.chapter+1}"
                        footer.text = "Could not read section · Tap for contents"
                        browser.alpha = 0f
                        contents = runCatching { source.value.contents }.getOrDefault(emptyList())
                    }
                }
            }
        }
    }

    val highlights =
        prefs
            .getStringSet("highlights", emptySet())
            .orEmpty()
            .map { HighlightedPassage.decode(it) }
            .sortedWith(compareBy({ it.place.chapter }, { it.place.offset }))
            .toMutableList()

    private fun saveHighlights() {
        prefs.edit().putStringSet("highlights", highlights.map { it.encode() }.toSet()).apply()
        layoutPage(JSONObject().put("page", current))
    }

    fun highlightSelection(mode: ActionMode) {
        val id = generation
        browser.evaluateJavascript("(()=>{ $paginate \n return selectionOffsets() })()") { data ->
            if (closed || id != generation) return@evaluateJavascript
            mode.finish()
            if (data == null || !data.startsWith("[")) {
                host.toast("Select a passage first")
                return@evaluateJavascript
            }
            val selection = JSONArray(data)
            val a = selection.getInt(0)
            val b = selection.getInt(1)
            if (a !in 0 until b || b > chapterText.length) return@evaluateJavascript
            val note =
                HighlightedPassage(
                    Place(chapter, a),
                    b,
                    chapterText.substring(a, min(a + 160, b)).trim(),
                )
            if (!highlights.contains(note)) highlights.add(note)
            saveHighlights()
        }
    }

    fun removeHighlight(note: HighlightedPassage) {
        highlights.remove(note)
        saveHighlights()
    }

    fun seek(percent: Int) {
        if (!loaded) return
        val (section, fraction) = source.value.locate(percent / 100.0)
        if (history.size >= 80) history.removeFirst()
        history.addLast(anchor)
        if (section == chapter) layoutPage(JSONObject().put("fraction", fraction))
        else {
            load(Place(section))
            pending.put("fraction", fraction)
        }
    }

    private fun layoutPage(target: JSONObject) {
        if (!loaded || closed) return
        val id = generation
        val saved = JSONArray()
        highlights
            .filter { it.place.chapter == chapter }
            .forEach { saved.put(JSONArray().put(it.place.offset).put(it.finish)) }
        target.put("saved", saved)
        val overlay = host.readingFocus
        target.put("focus", overlay?.mode?.geometry)
        overlay?.clearPage()
        browser.evaluateJavascript(
            "(()=>{ $paginate \n ${layoutStyles()} return paginate($target) })()"
        ) { data ->
            if (id != generation || closed) return@evaluateJavascript
            if (data == null || !data.startsWith("[")) {
                if (browser.width > 0 && browser.height > 0) {
                    browser.alpha = 1f
                    host.toast("Unable to paginate this section")
                }
                return@evaluateJavascript
            }
            val result = JSONArray(data)
            if (overlay === host.readingFocus) overlay?.page(result.getJSONArray(5))
            current = result.getInt(0)
            pages = result.getInt(1)
            start = result.getInt(2)
            end = result.getInt(3)
            val requested = target.optInt("offset", -1)
            anchor = Place(chapter, if (requested in start until end) requested else start)
            if (result.optString(4).isNotBlank()) header.text = result.getString(4)
            else header.text = title
            val fraction =
                if (current == pages - 1 && chapter == book.count - 1) 1f
                else anchor.offset.toFloat() / chapterText.length.coerceAtLeast(1)
            val progress = source.value.progress(chapter, fraction)
            prefs
                .edit()
                .putInt("page", chapter)
                .putInt("offset", anchor.offset)
                .putFloat("bookProgress", progress)
                .apply()
            footer.text =
                context.getString(
                    R.string.epub_progress,
                    current + 1,
                    pages,
                    (progress * 100).toInt(),
                )
            footer.contentDescription = "Section ${chapter+1}, page ${current+1} of $pages"
            browser.animate().alpha(1f).setDuration(110).start()
        }
    }

    fun go(
        place: Place,
        fragment: String = "",
        remember: Boolean = true,
        last: Boolean = false,
        match: Int = 0,
    ) {
        if (place.chapter !in 0 until book.count) return
        host.hideTools()
        if (remember && history.lastOrNull() != anchor) {
            if (history.size >= 80) history.removeFirst()
            history.addLast(anchor)
        }
        if (loaded && chapter == place.chapter && !last)
            layoutPage(
                JSONObject()
                    .put("offset", place.offset)
                    .put("fragment", fragment)
                    .put("match", match)
            )
        else load(place, fragment, last, match)
    }

    fun turn(direction: Int) {
        if (!loaded) {
            go(Place(chapter + direction), remember = false)
            return
        }
        host.hideTools()
        if (current + direction in 0 until pages)
            layoutPage(JSONObject().put("page", current + direction))
        else if (chapter + direction in 0 until book.count)
            go(Place(chapter + direction), remember = false, last = direction < 0)
        else host.toast(if (direction < 0) "Beginning of book" else "End of book")
    }

    fun toggleMark() {
        val saved = marked
        val next = if (saved) marks.filterNot(::here) else marks + Place(chapter, start)
        if (!saved) {
            val excerpt = chapterText.drop(start).take(100).replace(Regex("\\s+"), " ").trim()
            prefs
                .edit()
                .putString("excerpt${Place(chapter,start)}", excerpt.ifBlank { title })
                .apply()
        }
        prefs.edit().putStringSet("locations", next.map { it.toString() }.toSet()).apply()
        host.toast(if (saved) "Bookmark removed" else "Bookmark saved")
    }

    fun search(query: String, done: (List<Pair<String, Place>>) -> Unit) {
        val id = generation
        searchTask?.cancel(true)
        searchTask =
            searchWorker.submit {
                val hits = mutableListOf<Pair<String, Place>>()
                for (n in 0 until book.count) {
                    if (id != generation || closed || Thread.currentThread().isInterrupted)
                        return@submit
                    val text = runCatching { source.value.chapter(n).text }.getOrNull() ?: continue
                    var at = text.indexOf(query, ignoreCase = true)
                    while (at >= 0 && hits.size < 100) {
                        hits.add(
                            "${n+1}   ·   " +
                                text
                                    .substring(
                                        max(0, at - 28),
                                        min(text.length, at + query.length + 45),
                                    )
                                    .replace(Regex("\\s+"), " ") to Place(n, at)
                        )
                        at = text.indexOf(query, at + query.length, ignoreCase = true)
                    }
                    if (hits.size >= 100) break
                }
                post { if (!closed && id == generation) done(hits) }
            }
    }

    fun beginClip() {
        host.readingFocus?.suspendOverlay(true)
        host.hideTools()
        clipping = true
        host.toast("Draw a box to copy a passage to your notebook")
    }

    fun cancelClip() {
        host.readingFocus?.suspendOverlay(false)
        clipping = false
        clip.setEmpty()
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (clipping) {
            paint.color = 0x29156d60
            paint.style = Paint.Style.FILL
            canvas.drawRect(clip, paint)
            paint.color = green
            paint.strokeWidth = 2 * d
            paint.style = Paint.Style.STROKE
            canvas.drawRect(clip, paint)
        }
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            tapToken++
            x0 = e.x
            y0 = e.y
            swiping = false
        }
        if (selecting) return super.dispatchTouchEvent(e)
        if (clipping) {
            clip.set(x0, y0, e.x, e.y)
            clip.sort()
            clip.intersect(0f, 0f, width.toFloat(), height.toFloat())
            invalidate()
            if (action == MotionEvent.ACTION_UP) {
                if (clip.width() > 8 * d && clip.height() > 8 * d) {
                    val image =
                        Bitmap.createBitmap(
                            clip.width().toInt(),
                            clip.height().toInt(),
                            Bitmap.Config.ARGB_8888,
                        )
                    val canvas = Canvas(image)
                    canvas.translate(-clip.left, -clip.top)
                    clipping = false
                    draw(canvas)
                    val key = prefs.getInt("clipCount", 0) + 1
                    prefs
                        .edit()
                        .putInt("clipCount", key)
                        .putString("clip$key", anchor.toString())
                        .apply()
                    host.notebook?.addClip(image, key)
                }
                cancelClip()
            } else if (action == MotionEvent.ACTION_CANCEL) cancelClip()
            return true
        }
        val dx = e.x - x0
        val dy = e.y - y0
        val vertical = host.settings.getBoolean("vertical", false)
        val delta = if (vertical) dy else dx
        if (
            action == MotionEvent.ACTION_MOVE &&
                !swiping &&
                e.pointerCount == 1 &&
                abs(delta) > 32 * d &&
                abs(delta) > abs(if (vertical) dx else dy) &&
                e.eventTime - e.downTime < 500
        ) {
            swiping = true
            MotionEvent.obtain(e).also {
                it.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(it)
                it.recycle()
            }
        }
        if (swiping) {
            if (action == MotionEvent.ACTION_UP)
                turn((if (delta < 0) 1 else -1) * (if (rtl && !vertical) -1 else 1))
            return true
        }
        val consumed = super.dispatchTouchEvent(e)
        if (
            action == MotionEvent.ACTION_UP &&
                abs(dx) < 9 * d &&
                abs(dy) < 9 * d &&
                e.eventTime - e.downTime < 400
        ) {
            val token = tapToken
            val x = e.x
            val y = e.y
            postDelayed(
                {
                    if (!closed && token == tapToken && host.readingFocus?.tap(x, y) != true)
                        host.toggleTools()
                },
                95,
            )
        }
        return consumed || action == MotionEvent.ACTION_DOWN
    }

    fun close() {
        closed = true
        generation++
        removeCallbacks(resize)
        removeView(browser)
        browser.destroy()
        worker.execute { if (source.isInitialized()) source.value.close() }
        worker.shutdown()
        searchWorker.shutdownNow()
    }
}
