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


def _blocks(bs):
    """Los 4096 bloques de una sección, ya decodificados (no depende de cómo se empaquetan)."""
    def name(p):
        if isinstance(p, str):  # 26.3+: estado por defecto en forma corta
            return str(p)
        if "" in p and len(p) == 1:  # lista mixta: cada elemento va envuelto en {"": …}
            return name(p[""])
        n = str(p.get("Name", p.get("id")))
        props = p.get("Properties", p.get("properties"))
        if props:
            n += "[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]"
        return n
    pal = [name(p) for p in bs.get("palette", [])]
    data = bs.get("data")
    if not pal:
        return None
    if data is None or len(pal) == 1:
        return [pal[0]] * 4096
    bits = max(4, (len(pal) - 1).bit_length())
    per = 64 // bits
    mask = (1 << bits) - 1
    out = []
    for v in data:
        u = int(v) & 0xFFFFFFFFFFFFFFFF
        for j in range(per):
            if len(out) == 4096:
                break
            out.append(pal[(u >> (j * bits)) & mask] if ((u >> (j * bits)) & mask) < len(pal) else "?")
    return out


def fingerprint(tag):
    """Solo los bloques reales por sección: no cambia si el servidor solo re-guarda o re-empaqueta el chunk."""
    h = hashlib.sha1()
    sections = tag.get("sections") or tag.get("Level", {}).get("Sections") or []
    for s in sorted(sections, key=lambda s: int(s.get("Y", 0))):
        bs = s.get("block_states")
        if bs is None:
            continue
        blocks = _blocks(bs)
        if blocks is None or all(b in ("minecraft:air", "air") for b in blocks):
            continue
        h.update(str(int(s.get("Y", 0))).encode())
        h.update("|".join(blocks).encode())
    return h.hexdigest()


def scan(folder):
    out = {}
    for name in sorted(os.listdir(folder)):
        if not name.endswith(".mca"):
            continue
        for c in read_chunks(os.path.join(folder, name)):
            x, z = int(c.get("xPos", 0)), int(c.get("zPos", 0))
            solid = 0
            for sec in c.get("sections", []):
                bs = sec.get("block_states")
                bl = _blocks(bs) if bs is not None else None
                if bl:
                    solid += sum(1 for b in bl if not b.endswith("air"))
            out[f"{x},{z}"] = {"solid": solid, "fp": fingerprint(c), "status": str(c.get("status", c.get("Status", ""))), "dv": int(c.get("DataVersion", 0))}
    return out


def debug(folder_a, folder_b, key):
    """Muestra qué cambió en un chunk entre dos carpetas region/."""
    from collections import Counter
    x, z = (int(v) for v in key.split(","))
    def find(folder):
        name = os.path.join(folder, f"r.{x >> 5}.{z >> 5}.mca")
        for c in read_chunks(name):
            if int(c.get("xPos", 0)) == x and int(c.get("zPos", 0)) == z:
                return c
    a, b = find(folder_a), find(folder_b)
    print("claves antes:", sorted(k for k in a.keys()))
    print("claves después:", sorted(k for k in b.keys()))
    print("status:", a.get("status"), "->", b.get("status"))
    def secs(c):
        out = {}
        for s in c.get("sections", []):
            bs = s.get("block_states")
            if bs is None:
                continue
            bl = _blocks(bs)
            out[int(s.get("Y", 0))] = Counter(bl).most_common(4) if bl else None
        return out
    for label, c in (("antes", a), ("después", b)):
        for sec in c.get("sections", []):
            if int(sec.get("Y", 0)) in (-4, -3):
                bs = sec.get("block_states")
                print(label, "Y", int(sec.get("Y", 0)), "paleta cruda:", repr(bs.get("palette")[:4]) if bs is not None else None)
    sa, sb = secs(a), secs(b)
    for y in sorted(set(sa) | set(sb)):
        if sa.get(y) != sb.get(y):
            print("Y", y, "antes", sa.get(y), "\n     después", sb.get(y))


def main():
    if sys.argv[1] == "--debug":
        debug(sys.argv[2], sys.argv[3], sys.argv[4])
        return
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
        sa = sum(v.get("solid", 0) for v in a.values())
        sb = sum(b[k].get("solid", 0) for k in a if k in b)
        print(f"Bloques sólidos en esos chunks: antes {sa} | después {sb}")
        print(f"DataVersion convertidos: {dv_a} | después: {dv_b}")
        if changed:
            print("Ejemplos cambiados:", changed[:10])
        ok = len(a) > 0 and same >= len(a) * 0.95
        print("RESULTADO:", "OK — el servidor conservó el mundo" if ok else "FALLO — el servidor regeneró/perdió chunks")
        sys.exit(0 if ok else 1)
    json.dump(scan(sys.argv[1]), sys.stdout)


if __name__ == "__main__":
    main()
