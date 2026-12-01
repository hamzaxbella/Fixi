#!/usr/bin/env python3
"""Construit ui.html : intègre les captures de docs/screenshots (base64 + SHA-256 + taille) dans le plugin.

Usage : python3 design/figma-import/build.py   (depuis la racine du projet fixi)
À relancer après chaque nouvelle série de captures (FIXI_SCREENSHOTS=docs/screenshots mvn javafx:run).
"""
import base64
import hashlib
import json
import struct
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SHOTS = HERE.parent.parent / "docs" / "screenshots"


def png_size(data: bytes):
    if data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR":
        raise ValueError("pas un PNG valide")
    return struct.unpack(">II", data[16:24])


def main():
    spec = json.loads((HERE / "screens.json").read_text(encoding="utf-8"))
    total = 0
    for section in spec["sections"]:
        for s in section["screens"]:
            path = SHOTS / s["file"]
            if not path.is_file():
                sys.exit(f"Capture introuvable : {path}")
            data = path.read_bytes()
            s["width"], s["height"] = png_size(data)
            s["sha256"] = hashlib.sha256(data).hexdigest()
            s["b64"] = base64.b64encode(data).decode("ascii")
            s["id"] = Path(s["file"]).name.split("-")[0]
            total += 1
    template = (HERE / "ui.template.html").read_text(encoding="utf-8")
    payload = json.dumps(spec, ensure_ascii=False).replace("</", "<\\/")
    html = template.replace("/*__DATA__*/null", payload)
    (HERE / "ui.html").write_text(html, encoding="utf-8")

    # Empreintes publiées à côté du plugin : la preuve dans Figma doit retrouver exactement celles-ci.
    hashes = {s["file"]: {"sha256": s["sha256"], "size": f'{s["width"]}x{s["height"]}'}
              for sec in spec["sections"] for s in sec["screens"]}
    (HERE / "screens.sha256.json").write_text(json.dumps(hashes, indent=2, ensure_ascii=False) + "\n",
                                              encoding="utf-8")
    print(f"ui.html : {total} écrans intégrés ({(HERE / 'ui.html').stat().st_size / 1e6:.1f} Mo)")


if __name__ == "__main__":
    main()
