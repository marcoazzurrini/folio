package folio.reading

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

class EpubTest {
    private fun book(ncx: Boolean = false, extra: String = "", chapter: String = "Hello"): File {
        val file = File.createTempFile("folio", ".epub").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
            add(
                "META-INF/container.xml",
                """<container><rootfiles><rootfile full-path="Book/main.opf"/></rootfiles></container>""",
            )
            val nav =
                if (ncx) """media-type="application/x-dtbncx+xml" """ else """properties="nav" """
            add(
                "Book/main.opf",
                """<package><metadata><dc:title>A &amp; B</dc:title><dc:creator>Alex</dc:creator>$extra</metadata>
            <manifest><item id="a" href="Text/one%20two.xhtml"/><item id="b" href="first.xhtml"/><item id="nav" href="contents" $nav/></manifest>
            <spine toc="nav"><itemref idref="b"/><itemref idref="a"/></spine></package>""",
            )
            add("Book/Text/one two.xhtml", "<html><body>$chapter</body></html>")
            add("Book/first.xhtml", "<html><body><p>First</p></body></html>")
            add(
                "Book/contents",
                if (ncx)
                    """<ncx><navMap><navPoint><navLabel><text>Second</text></navLabel><content src="Text/one%20two.xhtml#topic"/></navPoint></navMap></ncx>"""
                else
                    """<nav epub:type="toc"><ol><li><a href="Text/one%20two.xhtml#topic">Second</a></li></ol></nav>""",
            )
        }
        return file
    }

    @Test
    fun spineAndBothNavigationFormats() {
        for (old in listOf(true, false)) Epub(book(old)).use {
            assertEquals("A & B", it.title)
            assertEquals("Alex", it.author)
            assertEquals("First", it.chapter(0).text.trim())
            assertEquals(ChapterLink("Second", 1, "topic"), it.contents.single())
        }
    }

    @Test
    fun inertContentAndLocalLinks() {
        Epub(
                book(
                    chapter =
                        """<script>alert(1)</script><iframe src="http://bad"></iframe><p onclick="bad()">Hello <b>reader</b></p><img src="https://bad"/><a href="../first.xhtml#back">Back</a><pre>a  b</pre>"""
                )
            )
            .use {
                val result = it.chapter(1)
                assertFalse(result.html.contains("bad"))
                assertTrue(result.html.contains("a  b"))
                assertTrue(result.html.contains("https://folio.invalid/go/0#back"))
            }
        assertNull(resolveEntry("Book/a", "../../secret"))
        assertNull(resolveEntry("Book/a", "%2e%2e/%2e%2e/secret"))
    }

    @Test
    fun scrubAcrossUnequalSections() {
        Epub(book(chapter = "Long paragraph. ".repeat(1200))).use {
            assertEquals(0 to 0.0, it.locate(0.0))
            assertEquals(1 to 1.0, it.locate(1.0))
            assertTrue(it.progress(0, 1f) < .01)
            for (p in 0..100) {
                val (section, part) = it.locate(p / 100.0)
                assertEquals(p / 100f, it.progress(section, part.toFloat()), .001f)
            }
        }
    }

    @Test
    fun diagramsAndSearchOffsets() {
        Epub(
                book(
                    chapter =
                        """<svg viewBox="0 0 32 32"><script>alert(1)</script><path onclick="bad()" d="M1 1L3 3"/></svg><p>After</p>"""
                )
            )
            .use {
                val part = it.chapter(1)
                assertEquals(1, part.text.indexOf("After"))
                val vector = part.diagrams.single().bytes.decodeToString()
                assertTrue(vector.contains("path"))
                assertFalse(vector.contains("alert") || vector.contains("onclick"))
            }
    }

    @Test
    fun fixedLayoutIsExplicitlyRejected() {
        assertFailsWith<IllegalArgumentException> {
            Epub(book(extra = """<meta property="rendition:layout">pre-paginated</meta>""")).close()
        }
    }
}
