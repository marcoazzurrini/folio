"""Generate a small, original PDF for the Android Files journey."""
from pathlib import Path
import sys

def fixture(destination):
    parts = [
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Count 4 /Kids [4 0 R 6 0 R 8 0 R 10 0 R] >>",
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    for n, color in enumerate([".1 .4 .35", ".95 .55 .2", ".2 .3 .75", ".6 .2 .3"], 1):
        content = f"BT /F1 32 Tf 50 700 Td (Viewport test {n}) Tj ET\n{color} rg 150 320 300 160 re f\n"
        parts.extend([
            f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Resources << /Font << /F1 3 0 R >> >> /Contents {3+2*n} 0 R >>",
            f"<< /Length {len(content)} >>\nstream\n{content}endstream",
        ])
    pdf = "%PDF-1.4\n"
    offsets = []
    for i, obj in enumerate(parts, 1):
        offsets.append(len(pdf))
        pdf += f"{i} 0 obj\n{obj}\nendobj\n"
    start = len(pdf)
    size = len(parts)+1
    pdf += f"xref\n0 {size}\n0000000000 65535 f \n"
    pdf += "".join(f"{n:010} 00000 n \n" for n in offsets)
    pdf += f"trailer\n<< /Size {size} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n"
    Path(destination).write_bytes(pdf.encode("ascii"))

if __name__ == "__main__":
    fixture(sys.argv[1])
