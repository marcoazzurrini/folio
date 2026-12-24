package folio.reading

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.zip.ZipFile
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist

data class ChapterLink(val title: String, val index: Int, val fragment: String = "")

data class Chapter(
    val html: String,
    val text: String,
    val heading: String,
    val imageOnly: Boolean,
    val diagrams: List<Illustration>,
)

data class Illustration(val mime: String, val bytes: ByteArray)

private fun decode(s: String) = URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")

private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

internal fun resolveEntry(base: String, ref: String): String? {
    val path =
        runCatching { decode(ref.substringBefore('#').substringBefore('?')) }.getOrNull()
            ?: return null
    if (path.isEmpty()) return base
    if (path.startsWith('/') || ':' in path || '\\' in path || '\u0000' in path) return null
    val stack = mutableListOf<String>()
    for (part in (base.substringBeforeLast('/', "") + "/" + path).split('/')) {
        when (part) {
            "",
            "." -> Unit
            ".." -> if (stack.isEmpty()) return null else stack.removeAt(stack.lastIndex)
            else -> stack.add(part)
        }
    }
    return stack.joinToString("/")
}

/** No archive extraction. The renderer receives only allowlisted markup and local images. */
class Epub(file: File) : AutoCloseable {
    private val zip = ZipFile(file)
    val title: String
    val author: String
    val language: String
    val rtl: Boolean
    val contents: List<ChapterLink>
    private val spine: List<String>
    private val coverPath: String?
    private val images: Map<String, String>
    val count
        get() = spine.size

    private val weights: LongArray

    // Approximate whole-book position by uncompressed section size. A cover and a
    // long chapter should not each account for half of a two-file publication.
    fun progress(section: Int, fraction: Float): Float {
        val size = weights[section + 1] - weights[section]
        return ((weights[section] + size.toDouble() * fraction.coerceIn(0f, 1f)) / weights.last())
            .toFloat()
    }

    fun locate(position: Double): Pair<Int, Double> {
        val target = (weights.last() * position.coerceIn(0.0, 1.0)).toLong()
        val section =
            weights.binarySearch(target).let { if (it < 0) -it - 2 else it }.coerceIn(0, count - 1)
        return section to
            (target - weights[section]).toDouble() / (weights[section + 1] - weights[section])
    }

    override fun close() = zip.close()

    private fun bytes(path: String, limit: Int): ByteArray {
        val entry = requireNotNull(zip.getEntry(path)) { "Missing EPUB resource" }
        require(entry.size in 0..limit.toLong()) { "EPUB resource too large" }
        return zip.getInputStream(entry).use { input ->
            val result = ByteArray(entry.size.toInt())
            var n = 0
            while (n < result.size) {
                val read = input.read(result, n, result.size - n)
                require(read > 0)
                n += read
            }
            require(input.read() == -1)
            result
        }
    }

    private fun xml(path: String) =
        Jsoup.parse(bytes(path, 4 * 1024 * 1024).inputStream(), null, "", Parser.xmlParser())

    init {
        try {
            require(zip.size() <= 30000)
            val root =
                requireNotNull(xml("META-INF/container.xml").selectFirst("rootfile"))
                    .attr("full-path")
            val pkg = xml(root)
            val metadata = requireNotNull(pkg.selectFirst("metadata"))
            require(
                metadata.select("meta[property=rendition:layout]").none {
                    it.text() == "pre-paginated"
                }
            ) {
                "Fixed-layout EPUBs are not supported yet"
            }
            title = metadata.selectFirst("*|title")?.text().orEmpty()
            author = metadata.select("*|creator").joinToString(", ") { it.text() }
            language =
                metadata.selectFirst("*|language")?.text()?.takeIf {
                    it.matches(Regex("[a-zA-Z0-9-]{1,35}"))
                } ?: "en"
            val manifest = pkg.select("manifest > item").associateBy { it.id() }
            fun path(item: Element?) = item?.let { resolveEntry(root, it.attr("href")) }
            val order = requireNotNull(pkg.selectFirst("spine"))
            rtl = order.attr("page-progression-direction") == "rtl"
            val refs = order.select("itemref")
            require(refs.size in 1..10000)
            spine =
                refs.map { ref ->
                    val resource = requireNotNull(path(manifest[ref.attr("idref")]))
                    require(zip.getEntry(resource) != null)
                    resource
                }
            weights = LongArray(spine.size + 1)
            spine.forEachIndexed { i, name ->
                weights[i + 1] = weights[i] + zip.getEntry(name).size.coerceIn(1, 8L * 1024 * 1024)
            }
            val encrypted = zip.getEntry("META-INF/encryption.xml")
            if (encrypted != null) {
                val protected =
                    xml(encrypted.name)
                        .select("*|CipherReference")
                        .map { resolveEntry("", it.attr("URI")) }
                        .toSet()
                require(spine.none { it in protected }) {
                    "This EPUB is protected. Choose a DRM-free copy."
                }
            }
            images =
                manifest.values
                    .mapNotNull { item ->
                        val type = item.attr("media-type").lowercase()
                        if (
                            type in
                                setOf(
                                    "image/jpeg",
                                    "image/png",
                                    "image/webp",
                                    "image/gif",
                                    "image/avif",
                                    "image/svg+xml",
                                )
                        )
                            path(item)?.let { it to type }
                        else null
                    }
                    .toMap()
            val coverId = metadata.selectFirst("meta[name=cover]")?.attr("content")
            coverPath =
                path(
                    manifest.values.firstOrNull {
                        "cover-image" in it.attr("properties").split(" ")
                    } ?: manifest[coverId]
                )
                    ?: images.keys.firstOrNull {
                        it.substringAfterLast('/').startsWith("cover.", true)
                    }
            val nav =
                path(manifest.values.firstOrNull { "nav" in it.attr("properties").split(" ") })
            val ncx =
                path(
                    manifest[order.attr("toc")]
                        ?: manifest.values.firstOrNull {
                            it.attr("media-type") == "application/x-dtbncx+xml"
                        }
                )
            contents =
                listOfNotNull(nav, ncx).firstNotNullOfOrNull { src ->
                    runCatching {
                            val doc = xml(src)
                            val entries =
                                if (src == nav) {
                                    val nodes = doc.select("nav")
                                    (nodes.firstOrNull { "toc" in it.attr("epub:type").split(" ") }
                                            ?: nodes.firstOrNull())
                                        ?.select("a[href]")
                                        .orEmpty()
                                        .map { it.text() to it.attr("href") }
                                } else
                                    doc.select("navPoint").map {
                                        it.selectFirst("navLabel")?.text().orEmpty() to
                                            it.selectFirst("content")?.attr("src").orEmpty()
                                    }
                            entries
                                .mapNotNull { (label, href) -> link(src, href, label) }
                                .takeIf { it.isNotEmpty() }
                        }
                        .getOrNull()
                } ?: spine.indices.map { ChapterLink("Section ${it+1}", it) }
        } catch (e: Exception) {
            zip.close()
            throw e
        }
    }

    private fun link(base: String, href: String, label: String): ChapterLink? {
        val index = spine.indexOf(resolveEntry(base, href) ?: return null)
        if (index < 0) return null
        val fragment = runCatching { decode(href.substringAfter('#', "")) }.getOrDefault("")
        return ChapterLink(label.ifBlank { "Section ${index+1}" }, index, fragment)
    }

    fun image(path: String): Illustration? {
        val type = images[path] ?: return null
        return runCatching {
                if (type == "image/svg+xml") xml(path).selectFirst("svg")?.let(::diagram)
                else Illustration(type, bytes(path, 16 * 1024 * 1024))
            }
            .getOrNull()
    }

    fun cover() = coverPath?.let(::image)

    // SVGs are served as isolated images. Drop executable elements and external references.
    private fun diagram(original: Element): Illustration {
        val svg = original.clone()
        svg.select(
                "script,foreignObject,style,image,use,animate,set,animateTransform,animateMotion"
            )
            .remove()
        for (element in svg.allElements) {
            for (attr in element.attributes().asList().toList()) {
                val key = attr.key.lowercase()
                if (
                    key.startsWith("on") ||
                        key.endsWith("href") ||
                        key == "style" ||
                        attr.value.contains("url(", true)
                )
                    element.removeAttr(attr.key)
            }
        }
        svg.attr("xmlns", "http://www.w3.org/2000/svg")
        if (svg.hasAttr("viewbox") && !svg.attributes().hasKey("viewBox")) {
            val box = svg.attr("viewbox")
            svg.removeAttr("viewbox")
            svg.attr("viewBox", box)
        }
        return Illustration("image/svg+xml", svg.outerHtml().toByteArray())
    }

    fun chapter(index: Int): Chapter {
        val base = spine[index]
        val raw = bytes(base, 8 * 1024 * 1024)
        val xhtml = Jsoup.parse(raw.inputStream(), null, "", Parser.xmlParser())
        val content = xhtml.selectFirst("body")
        val doc =
            if (content != null) {
                // Preserve self-closing XHTML anchors when normalizing into HTML.
                xhtml
                    .outputSettings()
                    .syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.html)
                    .prettyPrint(false)
                content.select("a:empty").forEach { it.appendText("") }
                Jsoup.parseBodyFragment(content.html())
            } else Jsoup.parse(raw.inputStream(), null, "")
        doc.select(
                "script,style,iframe,object,form,embed,video,audio,template,base,annotation,annotation-xml"
            )
            .remove()
        val diagrams = mutableListOf<Illustration>()
        doc.select("svg")
            .filter { it.parents().none { parent -> parent.normalName() == "svg" } }
            .forEach { svg ->
                val embedded = svg.selectFirst("image")
                if (embedded != null) {
                    val src = embedded.attr("xlink:href").ifEmpty { embedded.attr("href") }
                    svg.replaceWith(Element("img").attr("src", src))
                } else {
                    val slot = diagrams.size
                    diagrams.add(diagram(svg))
                    svg.replaceWith(
                        Element("img")
                            .attr("alt", svg.selectFirst("title")?.text().orEmpty())
                            .attr("data-figure", slot.toString())
                    )
                }
            }
        doc.select("img").forEach {
            val slot = it.attr("data-figure").toIntOrNull()
            if (slot != null && slot in diagrams.indices) {
                it.attr("src", "https://folio.invalid/figure/$index/$slot")
                return@forEach
            }
            val path = resolveEntry(base, it.attr("src"))
            if (path != null && path in images)
                it.attr("src", "https://folio.invalid/image/" + encode(path))
            else it.replaceWith(Element("span").text(it.attr("alt")))
        }
        doc.select("a[href]").forEach {
            val target = link(base, it.attr("href"), "")
            if (target == null) it.removeAttr("href")
            else
                it.attr(
                    "href",
                    "https://folio.invalid/go/${target.index}#" + encode(target.fragment),
                )
        }
        doc.select("a[name]").forEach { if (!it.hasAttr("id")) it.attr("id", it.attr("name")) }
        val safe = Cleaner(allowed).clean(doc)
        safe.outputSettings().prettyPrint(false)
        val body = safe.body()
        val name =
            contents.firstOrNull { it.index == index }?.title
                ?: body.selectFirst("h1,h2,h3")?.text()
                ?: "Section ${index+1}"
        // Match the WebView walker exactly, including one code unit for each image.
        val text = StringBuilder()
        body.traverse { node, _ ->
            if (node is org.jsoup.nodes.TextNode) text.append(node.wholeText)
            else if (node.nodeName() == "img") text.append('\uFFFC')
        }
        val onlyImage = body.text().isBlank() && body.select("img").size == 1
        val sections = contents.filter { it.index == index && it.fragment.isNotEmpty() }
        sections.forEach { entry ->
            val heading = body.getElementById(entry.fragment)
            heading?.attr("data-folio-heading", entry.title)
            if (heading?.normalName() in listOf("h1", "h2")) heading?.addClass("folio-start")
        }
        return Chapter(
            body.html(),
            text.toString(),
            if (onlyImage) title else name,
            onlyImage,
            diagrams,
        )
    }

    companion object {
        private val allowed =
            Safelist.none()
                .addTags(
                    *("a abbr address article aside b bdi bdo blockquote br caption cite code col colgroup dd del details dfn div dl dt em figcaption figure footer h1 h2 h3 h4 h5 h6 header hr i img ins kbd li main mark nav ol p pre q rp rt ruby s math mrow mi mn mo mtext msup msub mfrac msqrt mover munder ms mtable mtr mtd msubsup semantics samp section small span strong sub summary sup table tbody td tfoot th thead time tr u ul var wbr")
                        .split(" ")
                        .toTypedArray()
                )
                .addAttributes(":all", "id", "lang", "dir", "title")
                .addAttributes("a", "href")
                .addAttributes("img", "src", "alt")
                .addAttributes("td", "colspan", "rowspan")
                .addAttributes("th", "colspan", "rowspan")
                .addAttributes("ol", "start")
    }
}
