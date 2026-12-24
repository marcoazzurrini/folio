"""Small offline EPUB 3 with real navigation, an image, a note and long chapters."""
from zipfile import ZipFile, ZIP_DEFLATED
from PIL import Image, ImageDraw
from io import BytesIO

def make_epub(path):
    with ZipFile(path,"w") as z:
        z.writestr("mimetype","application/epub+zip")
        def add(key,markup):
            z.writestr(key,markup,compress_type=ZIP_DEFLATED)
        add("META-INF/container.xml",'<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="Book/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        add("Book/book.opf",'''<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">urn:folio:river</dc:identifier><dc:title>Reading a River</dc:title><dc:language>en</dc:language><dc:creator>Folio Field Guides</dc:creator><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata>
          <manifest><item id="nav" properties="nav" href="toc.xhtml" media-type="application/xhtml+xml"/>
          <item id="one" href="text/start.xhtml" media-type="application/xhtml+xml"/>
          <item id="two" href="text/end.xhtml" media-type="application/xhtml+xml"/>
          <item id="diagram" href="map.png" media-type="image/png"/></manifest>
          <spine><itemref idref="one"/><itemref idref="two"/></spine></package>''')
        def page(key,body):
            add("Book/"+key+".xhtml",'<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>River</title></head><body>'+body+'</body></html>')
        page("toc",'<nav epub:type="toc"><ol><li><a href="text/start.xhtml">The headwaters</a></li><li><a href="text/end.xhtml">At the delta</a></li></ol></nav>')
        diagram=Image.new("RGB",(640,180),"#e3f0e9")
        draw=ImageDraw.Draw(diagram)
        draw.line([(0,40),(160,40),(290,130),(440,130),(575,44),(640,44)],fill="#156d60",width=18)
        data=BytesIO()
        diagram.save(data,"PNG")
        add("Book/map.png",data.getvalue())
        page("text/start",'''<h1>The headwaters</h1><p>Start where the water first appears. Follow the small channels downstream and notice how each tributary changes the current. <a href="end.xhtml#delta">Visit the delta</a>.</p><figure><img src="../map.png" alt="Bends in the river"/><figcaption>Figure 1. A river bends around the higher ground.</figcaption></figure><h2>Measuring flow</h2><p>To estimate the rate of flow, multiply the cross-sectional area by the mean speed of the water.</p><pre><code>def discharge(area, velocity):
    return area * velocity</code></pre><table><tr><th>Reach</th><th>Depth</th></tr><tr><td>Upper</td><td>0.6 m</td></tr></table>'''+''.join(f'<p>Station {i}. Take another reading across the channel. The deepest point moves from bank to bank as the river turns. Record the distance along the bank before returning to the path.</p>' for i in range(1,62)))
        page("text/end",'<h1 id="delta">At the delta</h1><p>The river slows here. Fine grains settle in quiet water, building new ground where the channel meets the sea.</p><a href="start.xhtml">Return upstream</a>')
