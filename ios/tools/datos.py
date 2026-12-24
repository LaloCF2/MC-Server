"""Saca de la app de Android (Kotlin) las listas de objetos, kits, comandos, reglas y fallos, y las guarda en
CubeHost/Resources/datos.json para la app de iPhone. Así las dos apps comparten el mismo contenido.
Uso: python3 ios/tools/datos.py   (desde la raíz del repo)"""
import json, os, re
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "app/src/main/java/com/lalocf/cubehost")
read = lambda p: open(os.path.join(SRC, p), encoding="utf-8").read()

def block(s, start, open_="(", close=")"):
    """El texto entre paréntesis que empieza en [start]."""
    i = s.index(open_, s.index(start) + len(start) - 1); d = 0; j = i; q = None
    while True:
        c = s[j]
        if q:
            if s.startswith(q, j): j += len(q); q = None; continue
            if c == "\\" and q == '"': j += 2; continue
        elif s.startswith('"""', j): q = '"""'; j += 3; continue
        elif c == '"': q = '"'
        elif c == open_: d += 1
        elif c == close:
            d -= 1
            if d == 0: return s[i + 1:j]
        j += 1

def py(s):
    s = re.sub(r"^\s*//.*$", "", s, flags=re.M)
    s = re.sub(r"\s//[^\"\n]*$", "", s, flags=re.M)
    s = re.sub(r'("(?:[^"\\]|\\.)*") to ("(?:[^"\\]|\\.)*"|-?[\d.]+)', r"(\1, \2)", s)
    s = s.replace("listOf(", "L(").replace("mapOf(", "D(").replace("setOf(", "L(")
    s = re.sub(r"\btrue\b(?=\s*[,)])", "True", s); s = re.sub(r"\bfalse\b(?=\s*[,)])", "False", s)
    return s

L = lambda *a: list(a)
D = lambda *a: dict(a)
out = {}

# ---- La Forja
f = read("tools/ItemForge.kt")
MAT = {"netherite": "netherite", "diamond": "diamante", "iron": "hierro", "golden": "oro", "stone": "piedra", "wooden": "madera", "chainmail": "malla", "leather": "cuero"}
items = []
body = block(f, "val ITEMS: List<ItemDef> = buildList {", "{", "}")
for m in re.finditer(r'listOf\(((?:"\w+" to "[^"]+",?\s*)+)\)\s*\.forEach \{ \(m, n\) ->(.*?)\}\s*(?=\n\s*(?:add|listOf|\}|$))|add\(ItemDef\("(\w+)", "([^"]+)", Kind\.(\w+)(?:, "(\w+)")?\)\)', body, re.S):
    if m.group(1):
        for mat, n in re.findall(r'"(\w+)" to "([^"]+)"', m.group(1)):
            for i, nm, k, sl in re.findall(r'ItemDef\("\$\{m\}(\w+)", "([^"]+)", Kind\.(\w+)(?:, "(\w+)")?\)', m.group(2)):
                items.append({"id": mat + i, "name": nm.replace("$n", n), "kind": k, "slot": sl or "mainhand"})
    else: items.append({"id": m.group(3), "name": m.group(4), "kind": m.group(5), "slot": m.group(6) or "mainhand"})
out["items"] = items
TAGS = dict(re.findall(r'(\b[A-Z]+) = "(\w+)"', f))
out["enchants"] = [{"id": a, "name": b, "max": int(c), "tags": [TAGS[t.strip()] for t in d.split(",")]} for a, b, c, d in re.findall(r'EnchDef\("(\w+)", "([^"]+)", (\d+), setOf\(([^)]*)\)\)', f)]
out["attrs"] = [{"id": a, "name": b, "hint": c, "amount": float(d)} for a, b, c, d in re.findall(r'AttrDef\("(\w+)", "([^"]+)", "([^"]+)", ([\d.]+)\)', f)]
pairs = lambda name: [{"id": a, "name": b} for a, b in re.findall(r'"(\w+)" to "([^"]+)"', block(f, name + " = listOf("))]
out["colors"] = pairs("val COLORS"); out["effects"] = pairs("val EFFECTS")

def e(*p): return dict(p)
def Fx(i, l, s): return {"id": i, "level": l, "seconds": s}
def Attr(i, a): return {"id": i, "amount": a}
def Forged(item, count=1, enchants=None, name="", color="gold", unbreakable=False, glint=False, attrs=None, effects=None, potionColor=None):
    return {"item": item, "count": count, "enchants": enchants or {}, "name": name, "color": color, "unbreakable": unbreakable, "glint": glint, "attrs": attrs or [], "effects": effects or [], "potionColor": potionColor, "lore": []}
def armor(mat, prot, extra=None, unbreakable=True, name="", color="gold", attrs=None):
    r = []
    for piece in ("helmet", "chestplate", "leggings", "boots"):
        en = {"protection": prot, **(extra or {})}
        if piece == "boots": en["feather_falling"] = max(4, prot // 10)
        r.append(Forged(f"{mat}_{piece}", 1, en, name, color, unbreakable, False, attrs))
    return r
def Kit(id, name, icon, desc, items, effects=None, group="PvP"):
    return {"id": id, "name": name, "icon": "mc." + icon, "desc": desc, "items": items, "effects": effects or [], "group": group}
out["kits"] = eval("L(" + py(block(f, "val BUILTIN_KITS: List<Kit> by lazy {\n        listOf(")) + ")")

# ---- Comandos
c = read("tools/Commands.kt")
for n in ("ITEMS", "EFFECTS", "MOBS", "GAMEMODES", "STRUCTURES", "BIOMES", "ENCHANTS"): globals()[n] = re.findall(r'"(\w+)"', block(c, f"val {n} = listOf("))
P = lambda k: lambda key, label, default="": {"key": key, "label": label, "kind": k, "options": [], "default": default}
p, txt, n = P("PLAYER"), P("TEXT"), P("NUMBER")
def t(key, label, default="@a"): return {"key": key, "label": label, "kind": "TARGET", "options": [], "default": default}
def ch(key, label, options, default=None): return {"key": key, "label": label, "kind": "CHOICE", "options": options, "default": default or options[0]}
def cmd(title, desc, template, *params, danger=False, needs=None):
    if params and isinstance(params[0], list): params = params[0]
    return {"title": title, "desc": desc, "template": template, "params": list(params), "danger": danger, "needs": needs}
CI = {"Earth": "globe.americas.fill", "Speed": "speedometer", "AccountGroup": "person.2.fill", "ShieldHalf": "lock.shield.fill", "Chat": "text.bubble.fill", "Cow": "hare.fill", "Brick": "square.grid.3x3.fill", "Server": "server.rack", "Palette": "paintpalette.fill"}
def CmdCategory(name, icon, cmds): return {"name": name, "icon": CI[icon], "cmds": cmds}
b = block(c, "val categories: List<CmdCategory> by lazy {\n        listOf(")
b = re.sub(r'\$\{Mc\.attr\("(\w+)"\)\}', r"<\1>", b)
b = re.sub(r'\{ ("(?:[^"\\]|\\.)*")(\.repeat\((\d)\))? \}', lambda m: m.group(1) + (f" * {m.group(3)}" if m.group(3) else ""), b)
out["commands"] = eval("L(" + re.sub(r"\bc\((?=\")", "ch(", py(b)) + ")", globals())
out["structures"] = STRUCTURES; out["biomes"] = BIOMES; out["mobs"] = MOBS

# ---- Reglas del juego
g = read("ui/screens/GameRulesScreen.kt")
def Rule(name, legacy, title, desc, default, number=False, inverted=False):
    return {"name": name, "legacy": legacy, "title": title, "desc": desc, "default": default, "number": number, "inverted": inverted}
SI = {"Jugadores": "heart.fill", "Mobs": "ladybug.fill", "Lo que se tira": "shippingbox.fill", "Mundo": "globe.americas.fill", "Chat y comandos": "text.bubble.fill", "Anti-trampas": "shield.fill"}
rules = []; cur = None
for line in g.splitlines():
    m = re.search(r'^\s*"([^"]+)" to listOf\(', line)
    if m and m.group(1) in SI: cur = {"name": m.group(1), "icon": SI[m.group(1)], "rules": []}; rules.append(cur)
    m = re.search(r"^\s*(Rule\(.*\)),?\s*$", line)
    if m: cur["rules"].append(eval(re.sub(r"\bnull\b", "None", py(m.group(1)))))
out["rules"] = rules
pre = []
for m in re.finditer(r'Preset\(\s*"([^"]+)",\s*"([^"]+)",\s*mapOf\(([^)]*)\)', g): pre.append({"name": m.group(1), "desc": m.group(2), "values": dict(re.findall(r'"(\w+)" to "([^"]+)"', m.group(3)))})
out["presets"] = [{"name": "Normal", "desc": "Como el juego original", "values": {r["name"]: r["default"] for s in rules for r in s["rules"]}}] + pre

# ---- Fallos explicados
d = read("server/LogDoctor.kt")
b = block(d, "private val rules = listOf(")
b = re.sub(r'\br\("""', 'R(r"""', re.sub(r"^\s*//.*$", "", b, flags=re.M)); b = re.sub(r"Issue(?:Level|Fix)\.(\w+)", r'"\1"', b)
def R(rx, level, title, meaning, solution, fix="NONE"):
    for a, z in (("en un teléfono no existen", "en un iPhone no existen"), ("Aviso normal en Android", "Aviso normal en iPhone"), ("no funciona en Android", "no funciona en iPhone"), ("la librería WebRTC para Android", "la librería WebRTC para iPhone")):
        title, meaning, solution = title.replace(a, z), meaning.replace(a, z), solution.replace(a, z)
    return {"rx": rx, "level": level, "title": title, "meaning": meaning, "solution": solution, "fix": fix}
out["doctor"] = eval("L(" + b + ")")

# ---- Plugins sugeridos
s = read("updates/Sources.kt")
out["plugins"] = [{"id": a, "name": b_, "desc": c_, "source": d_, "project": e_, "file": f_, "core": g_ == "true"} for a, b_, c_, d_, e_, f_, g_ in
                  re.findall(r'PluginDef\("(\w+)", "([^"]+)", "([^"]+)", "(\w+)", "([\w-]+)", "([^"]+)", (true|false)\)', s)]
pr = read("tools/Protection.kt")
out["protection"] = [{"id": a, "title": b_, "plugin": c_, "runtime": d_, "what": e_} for a, b_, c_, d_, e_ in re.findall(r'Item\("(\w+)", "([^"]+)", "([^"]+)", "([^"]+)", "\w+", "([^"]+)"\)', pr)]
# ---- Terrenos y webs
ct = read("tools/Content.kt")
out["terrains"] = [{"slug": a, "name": b_, "desc": c_, "icon": "mc." + d_, "worldgen": e_ == "true"} for a, b_, c_, d_, e_ in re.findall(r'Pack\("([\w-]+)", "([^"]+)", "([^"]+)", "(\w+)", (true|false)\)', ct)]
out["sites"] = [{"id": a, "name": b_, "url": c_, "desc": d_, "icon": "mc." + e_, "group": f_} for a, b_, c_, d_, e_, f_ in re.findall(r'Site\("(\w+)", "([^"]+)", "([^"]+)", "([^"]+)", "(\w+)", "([^"]+)"\)', ct)]
# ---- Iconos del juego (Material Design Icons, Apache 2.0, y los dibujados para CubeHost)
from fontTools.svgLib.path import parse_path
from fontTools.pens.recordingPen import RecordingPen
gi = read("ui/components/GameIcons.kt")
used = {k["icon"][3:] for n in ("kits", "terrains", "sites") for k in out[n]} | set("Sword Axe Pickaxe Shovel Hoe Spear Turtle Helmet Chestplate Leggings Boots Potion Flask Arrows Arrow Apple Steak Drumstick Bread Bed Torch Mace Trident BowArrow Crossbow WindGust Snowflake Pearl Elytra Shield Hook Shears Fire Water Totem Xp Firework Web Bomb Crystal Stick Compass CubeFull Pine Diamond".split())
icons = {}
for m in re.finditer(r'val (\w+) by (?:icon\("\w+", "([^"]+)"\)|lazy\(LazyThreadSafetyMode\.NONE\) \{(.*?)\n    \})', gi, re.S):
    if m.group(1) not in used: continue
    d = m.group(2) or re.search(r'addPathNodes\("([^"]+)"\)', m.group(3)).group(1)
    pen = RecordingPen(); parse_path(d, pen); o = []; f2 = lambda p: f"{p[0]:.2f} {p[1]:.2f}"
    for op, a in pen.value:
        if op in ("moveTo", "lineTo"): o.append(("M " if op == "moveTo" else "L ") + f2(a[0]))
        elif op == "curveTo": o.append("C " + " ".join(map(f2, a)))
        elif op == "qCurveTo": o.append("Q " + " ".join(map(f2, a)))
        elif op == "closePath": o.append("Z")
    icons[m.group(1)] = ("E " if "EvenOdd" in (m.group(3) or "") else "N ") + " ".join(o)
assert not used - set(icons), used - set(icons)
out["icons"] = icons
dst = os.path.join(ROOT, "ios/CubeHost/Resources/datos.json")
json.dump(out, open(dst, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
print({k: len(v) for k, v in out.items()}, os.path.getsize(dst))
