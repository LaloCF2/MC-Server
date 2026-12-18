"""Huella de los chunks de una carpeta region/ para saber si el servidor los cargó o los regeneró.

Uso: python3 region_fp.py <carpeta_region> > huellas.json
     python3 region_fp.py --compare antes.json despues.json
"""
import hashlib
import io
import json
import os
import struct
import sys
import zlib

import nbtlib


def read_chunks(path):
    data = open(path, "rb").read()
    for i in range(1024):
        loc = data[i * 4:i * 4 + 4]
        off = struct.unpack(">I", b"\0" + loc[:3])[0]
        if off == 0:
            continue
        start = off * 4096
        length = struct.unpack(">I", data[start:start + 4])[0]
        comp = data[start + 4]
        payload = data[start + 5:start + 4 + length]
        if comp == 2:
            raw = zlib.decompress(payload)
        elif comp == 1:
            import gzip
            raw = gzip.decompress(payload)
        elif comp == 3:
            raw = payload
        else:
            continue
        yield nbtlib.File.parse(io.BytesIO(raw))


def fingerprint(tag):
    """Solo los bloques (paleta + datos) por sección: no cambia si el servidor solo re-guarda el chunk."""
    h = hashlib.sha1()
    sections = tag.get("sections") or tag.get("Level", {}).get("Sections") or []
    for s in sorted(sections, key=lambda s: int(s.get("Y", 0))):
        bs = s.get("block_states")
        if bs is None:
            continue
        pal = [str(p) if isinstance(p, str) else str(p.get("Name")) for p in bs.get("palette", [])]
        if pal == ["minecraft:air"]:
            continue
        h.update(str(int(s.get("Y", 0))).encode())
        h.update("|".join(pal).encode())
        d = bs.get("data")
        if d is not None:
            h.update(b"".join(int(x).to_bytes(8, "big", signed=True) for x in d))
    return h.hexdigest()


def scan(folder):
    out = {}
    for name in sorted(os.listdir(folder)):
        if not name.endswith(".mca"):
            continue
        for c in read_chunks(os.path.join(folder, name)):
            x, z = int(c.get("xPos", 0)), int(c.get("zPos", 0))
            out[f"{x},{z}"] = {"fp": fingerprint(c), "status": str(c.get("status", c.get("Status", ""))), "dv": int(c.get("DataVersion", 0))}
    return out


def main():
    if sys.argv[1] == "--compare":
        a = json.load(open(sys.argv[2]))
        b = json.load(open(sys.argv[3]))
        if "--area" in sys.argv:
            i = sys.argv.index("--area")
            x0, z0, x1, z1 = (int(v) for v in sys.argv[i + 1:i + 5])
            def inside(k):
                x, z = (int(v) for v in k.split(","))
                return x0 <= x <= x1 and z0 <= z <= z1
            a = {k: v for k, v in a.items() if inside(k)}
            print(f"Comparando solo los chunks cargados a la fuerza ({x0},{z0})..({x1},{z1})")
        same = sum(1 for k in a if k in b and a[k]["fp"] == b[k]["fp"])
        changed = [k for k in a if k in b and a[k]["fp"] != b[k]["fp"]]
        missing = [k for k in a if k not in b]
        print(f"Chunks convertidos: {len(a)} | iguales después del servidor: {same} | cambiados: {len(changed)} | ya no están: {len(missing)}")
        dv_a = sorted({v['dv'] for v in a.values()})
        dv_b = sorted({v['dv'] for v in b.values()})
        print(f"DataVersion convertidos: {dv_a} | después: {dv_b}")
        if changed:
            print("Ejemplos cambiados:", changed[:10])
        ok = len(a) > 0 and same >= len(a) * 0.95
        print("RESULTADO:", "OK — el servidor conservó el mundo" if ok else "FALLO — el servidor regeneró/perdió chunks")
        sys.exit(0 if ok else 1)
    json.dump(scan(sys.argv[1]), sys.stdout)


if __name__ == "__main__":
    main()
