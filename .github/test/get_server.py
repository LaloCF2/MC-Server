"""Baja Paper estable y los plugins pedidos, eligiendo la versión igual que la app (Sources.kt)."""
import time, urllib.error, json, re, sys, os, urllib.request, urllib.parse
UA = "CubeHost-CI/1.0 (https://github.com/LaloCF2/MC-Server)"

def req(u):
    # La página de Geyser a veces falla un rato
    for i in range(16):
        try: return urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": UA}), timeout=60)
        except urllib.error.HTTPError as e:
            if e.code < 500 or i == 15: raise
            time.sleep(20)

def get(u):
    return json.load(req(u))

def save(u, path):
    with req(u) as r, open(path, "wb") as f:
        f.write(r.read())

def paper():
    p = get("https://fill.papermc.io/v3/projects/paper")
    vs = [v for g in p["versions"].values() for v in g if re.fullmatch(r"\d+(\.\d+)*", v)]
    vs.sort(key=lambda v: [int(x) for x in v.split(".")], reverse=True)
    for v in vs:
        st = [b for b in get(f"https://fill.papermc.io/v3/projects/paper/versions/{v}/builds") if b.get("channel", "").upper() in ("STABLE", "RECOMMENDED")]
        if st:
            b = max(st, key=lambda b: b["id"])
            return v, b["id"], b["downloads"]["server:default"]["url"]

def modrinth(slug, mc):
    base = f"https://api.modrinth.com/v2/project/{slug}/version?loaders=" + urllib.parse.quote('["paper","spigot","bukkit","purpur"]')
    arr = get(base + "&game_versions=" + urllib.parse.quote(json.dumps([mc])))
    exact = bool(arr)
    if not arr:
        arr = get(base)
    v = next((x for x in arr if x["version_type"] == "release"), arr[0])
    f = next((x for x in v["files"] if x["primary"]), v["files"][0])
    return v, f, exact

mc, build, url = paper()
os.makedirs("plugins", exist_ok=True)
save(url, "paper.jar")
print(f"Paper {mc} build {build}")
for slug in sys.argv[1:]:
    try:
        if slug in ("geyser", "floodgate"):
            save(f"https://download.geysermc.org/v2/projects/{slug}/versions/latest/builds/latest/downloads/spigot", f"plugins/{slug}.jar")
            print(f"{slug}: última")
            continue
        v, f, exact = modrinth(slug, mc)
        save(f["url"], f"plugins/{slug}.jar")
        print(f"{slug}: {v['version_number']} · {'para ' + mc if exact else 'NO dice ' + mc + ' (dice ' + ','.join(v['game_versions'][-3:]) + ')'} · {f['filename']}")
    except Exception as e:
        print(f"{slug}: ERROR {e}")
