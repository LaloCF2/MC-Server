"""Usa la app de verdad  en un emulador: la instala, enciende el servidor, entra a todas las pantallas y guarda capturas."""
import os, re, subprocess, sys, time
import uiautomator2 as u2

OUT = os.environ.get("OUT", "capturas"); os.makedirs(OUT, exist_ok=True)
MODE = os.environ.get("MODE", "full")
PKG = "com.lalocf.cubehost"
fails = []

def sh(c, t=60):
    return subprocess.run(["adb", "shell", c], capture_output=True, text=True, timeout=t).stdout

subprocess.run(["adb", "root"]); time.sleep(4); subprocess.run(["adb", "wait-for-device"])
d = u2.connect()
d.jsonrpc.setConfigurator({"waitForIdleTimeout": 0, "waitForSelectorTimeout": 0})
W, H = d.window_size()
n = 0

def shot(name):
    global n
    n += 1
    time.sleep(1.0)
    d.screenshot(f"{OUT}/{n:02d}_{name}.png")
    print("captura", n, name, flush=True)

def has(t, exact=False):
    return d(text=t).exists or (not exact and d(textContains=t).exists)

def wait(t, sec=15):
    end = time.time() + sec
    while time.time() < end:
        d(text="Wait").click_exists(0)  # "System UI no responde" del emulador
        if has(t): return True
        time.sleep(0.5)
    return False

def el(t):
    e = d(text=t)
    return e if e.exists else d(textContains=t)

def swipe(up=True, frac=0.45):
    x = W // 2
    a, b = int(H * 0.72), int(H * (0.72 - frac))
    d.swipe(x, a, x, b, 0.35) if up else d.swipe(x, b, x, a, 0.35)
    time.sleep(0.7)

def top():
    for _ in range(9): d.swipe(W // 2, int(H * 0.35), W // 2, int(H * 0.85), 0.08)
    time.sleep(0.6)

def find(t, tries=18):
    for _ in range(tries):
        e = el(t)
        if e.exists:
            b = e.info["bounds"]; y = (b["top"] + b["bottom"]) // 2
            if H * 0.09 < y < H * 0.84: return e
        swipe(frac=0.3)
    e = el(t)  # al final de la lista ya no sube más: vale aunque esté abajo
    if e.exists and (e.info["bounds"]["top"] + e.info["bounds"]["bottom"]) // 2 < H * 0.93: return e
    return None

def tap(t, tries=18, must=True):
    e = find(t, tries)
    if e is None:
        if must: fails.append(f"no se encontró: {t}"); print("FALLA no se encontró", t, flush=True); shot("falla_" + re.sub(r"\W+", "_", t))
        return False
    e.click(); time.sleep(1.2)
    return True

def check(ok, what):
    print(("OK    " if ok else "FALLA ") + what, flush=True)
    if not ok: fails.append(what); shot("falla")

def back():
    d.press("back"); time.sleep(1.2)

def alive():
    return PKG in sh("pidof " + PKG + " >/dev/null && echo " + PKG)

def home():
    for _ in range(7):
        if d(description="Plugins").exists and d(description="Consola").exists: break
        if PKG not in d.app_current().get("package", ""): d.app_start(PKG); time.sleep(3); continue
        back()
    d(description="Inicio").click_exists(2); time.sleep(0.8); top()

# ---------- Instalar ----------
sh("cmd uimode night yes")
sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
d.app_start(PKG); time.sleep(5)
check(wait("Empezar", 150), "abre la app"); shot("bienvenida")
tap("Empezar"); tap("Leí y acepto"); tap("Continuar")
wait("Versión de Minecraft", 20); time.sleep(8); shot("configurar")
tap("Instalar todo", 14); time.sleep(20); shot("instalando")
ok = False
for _ in range(12):  # si una página de descargas falla, se vuelve a intentar como lo haría una persona
    ok = wait("Iniciar servidor", 90)
    if ok: break
    if has("Algo falló"): shot("reintento"); d(textContains="eintentar").click_exists(2); time.sleep(20)
check(ok, "instala Java, Paper y Geyser")
if not ok: print(sh("logcat -d -t 200")); sys.exit(1)
print("dispositivo:", sh("cat /proc/meminfo | head -2"), flush=True)
root = sh(f"pm dump {PKG} | grep dataDir | head -1").split("=")[-1].strip() or f"/data/data/{PKG}"
srv = f"{root}/files/server"
uid = sh(f"stat -c %u {root}").strip()

def start_server(limit):
    home(); tap("Iniciar servidor"); t0 = time.time(); time.sleep(4)
    if d(textMatches="(?i)allow|permitir").exists:
        shot("permiso_bateria"); d(textMatches="(?i)allow|permitir").click(); time.sleep(1.5)
    shot("encendiendo")
    seen = set()
    while time.time() - t0 < limit:
        if d(text="En línea").exists: break
        m = sh(f"ps -A -o PID,RSS,NAME | grep -w java")
        for x in d.xpath("//*[contains(@text,'Cargando') or contains(@text,'Preparando') or contains(@text,'Encendiendo') or contains(@text,'Abriendo') or contains(@text,'Descargando') or contains(@text,'atoró')]").all():
            if x.text not in seen: seen.add(x.text); print(f"  {int(time.time()-t0):4d}s {x.text} | java {m.strip()}", flush=True)
        time.sleep(3)
    ok = d(text="En línea").exists
    check(ok, f"el servidor enciende ({int(time.time()-t0)} s)")
    print("memoria de Java:", sh("ps -A -o PID,RSS,NAME | grep -w java"), sh("cat /proc/meminfo | head -3"), flush=True)
    time.sleep(12)
    log = sh(f"cat {srv}/logs/latest.log")
    check("Disabling Geyser" not in log and ("signaling started" in log or "Started Geyser" in log), "Geyser quedó encendido (Bedrock puede entrar)")
    lines = log.splitlines()
    bad = [i for i, l in enumerate(lines) if "/ERROR]" in l or "/WARN]" in l]
    print("--- avisos y errores del servidor ---"); print("\n".join(x[:230] for i in bad[:40] for x in lines[i:i+2] if not x.startswith("\tat")), flush=True)
    return ok

if MODE == "low":
    # Android cierra el servidor mientras se crea el mundo: la app debe reparar el mundo y encender sola
    home(); tap("Iniciar servidor"); time.sleep(4)
    if d(textMatches="(?i)allow|permitir").exists: d(textMatches="(?i)allow|permitir").click()
    for _ in range(900):
        if "Preparing level" in sh(f"cat {srv}/logs/latest.log 2>/dev/null"): break
        time.sleep(1)
    time.sleep(6); sh("pkill -9 -w java || kill -9 $(pidof java)"); print("cortado:", sh(f"ls {root}/files; ls {srv}/world {srv}/world/dimensions/minecraft"), flush=True); time.sleep(3); shot("cortado")
    d(text="Entendido").click_exists(8)
    ok = wait("En línea", 1500); check(ok, "después de un corte al crear el mundo, enciende sola"); shot("reparado")
    print(sh(f"ls {root}/files {srv}; tail -5 {srv}/logs/latest.log"), flush=True); time.sleep(20)
    check("creando-world" not in sh(f"ls {root}/files"), "el mundo quedó marcado como terminado")
    home(); shot("en_linea")
    tap("Consola", 1, False); d(description="Consola").click_exists(2); time.sleep(2); shot("consola")
    print(sh(f"cat {srv}/server.properties | grep -E 'distance|pause|max-players'"))
    print("\n".join(["FALLAS:"] + fails)); sys.exit(1 if fails else 0)

if MODE == "nuevo":
    def ajustes(): home(); d(description="Más").click_exists(3); time.sleep(1.5); top(); swipe(); swipe(); tap("Ajustes")
    ajustes(); shot("ajustes"); swipe(); shot("ajustes_2"); top()
    tap("Automático"); tap("Saludar al entrar"); shot("auto_saludo"); tap("Regalo la primera vez"); shot("auto_regalo"); swipe(); tap("Limpiar el suelo"); shot("auto_tiempos"); swipe(); shot("auto_comandos"); back()
    top(); tap("Nombre e icono"); shot("nombre"); swipe(); shot("nombre_2"); back()
    top(); tap("Ajuste fino"); tap("Ajustar a mano"); time.sleep(1); shot("fino"); swipe(); shot("fino_2"); back()
    home(); tap("Terrenos"); time.sleep(1); tap("Mundo nuevo", 14, False); shot("mundo_nuevo"); back(); back()
    start_server(900); shot("en_linea")
    print(sh(f"cat {root}/files/automatico.json; grep -E 'distance' {srv}/server.properties; grep -A8 'spawn-limits' {srv}/bukkit.yml; ls {root}/files | grep creando"))
    check('"welcome":true' in sh(f"cat {root}/files/automatico.json"), "se guarda lo de Automático")
    ajustes(); tap("Opciones de Bedrock"); shot("bedrock"); tap("Logros de Xbox"); time.sleep(1)
    check("xbox-achievements-enabled: true" in sh(f"cat {srv}/plugins/Geyser-Spigot/config.yml"), "las opciones de Bedrock cambian Geyser"); back()
    ajustes(); tap("Horario"); tap("Usar horario"); time.sleep(1); shot("horario"); check('"on":true' in sh(f"cat {root}/files/horario.json"), "el horario se guarda"); tap("Usar horario"); back()
    home(); tap("Chat"); shot("chat"); back()
    # Entrar desde fuera de casa: puerto del módem (control.py modem) y modo en línea
    M = subprocess.Popen([sys.executable, "-u", ".github/test/control.py", "modem", "10.0.2.2", "2400"], stdout=open("/tmp/modem.txt", "w"), stderr=subprocess.STDOUT)
    home(); tap("Conectar"); time.sleep(1.5); shot("formas"); tap("Modo en línea de Geyser"); tap("Activar modo en línea"); top(); tap("Abrir puertos del módem"); tap("Abrir el puerto automáticamente")
    check(wait("Para tus amigos", 25), "el módem abre el puerto"); shot("puerto"); top(); shot("compartir"); home()
    tap("Detener"); wait("Iniciar servidor", 90); time.sleep(2); start_server(600); home()
    for _ in range(24):
        if "Registered with the external" in sh(f"cat {srv}/logs/latest.log"): break
        time.sleep(5)
    print("\n".join([l[:300] for l in sh(f"cat {srv}/logs/latest.log").splitlines() if "Geyser" in l or "nethernet" in l.lower()][-25:]), flush=True); time.sleep(3); shot("en_linea_fuera")
    print(sh(f"grep -nE 'advertise-addresses|assisted-joins|deregister|  mode:' {srv}/plugins/Geyser-Spigot/config.yml; grep -hE 'external signaling|STUN discovery|NXS' {srv}/logs/latest.log"), open("/tmp/modem.txt").read(), flush=True)
    check('["' in sh(f"grep advertise-addresses {srv}/plugins/Geyser-Spigot/config.yml") , "Geyser anuncia la dirección de internet")
    tap("Conectar"); time.sleep(1.5); shot("formas_en_linea"); home()
    # Leer un QR con la cámara
    tap("A distancia"); tap("Controlar otro"); tap("Leer QR"); time.sleep(3)
    for _ in range(2): d(textMatches="(?i)allow|while using the app|permitir").click_exists(3); time.sleep(1)
    time.sleep(4); print("cámara:", d.app_current()); shot("leer_qr"); check(alive() and "QrActivity" in d.app_current().get("activity", ""), "abre la cámara para leer el QR"); d.press("back"); time.sleep(1.5); home()
    # Control a distancia: otro aparato (control.py) maneja este servidor; luego esta app maneja otro
    sys.path.insert(0, ".github/test"); import control, json
    home(); tap("A distancia"); shot("distancia"); tap("Agregar aparato"); shot("agregar"); d(className="android.widget.EditText").set_text("Mi iPhone"); time.sleep(2.5)
    for _ in range(3):
        d(text="Crear código").click_exists(2); time.sleep(2)
        if has("Copiar código"): break
        d(text="Agregar aparato").click_exists(2); time.sleep(2)
    shot("qr"); tap("Listo", 1); time.sleep(6); shot("distancia_lista")
    k = json.loads(sh(f"cat {root}/files/control.json"))["devices"][0]["k"]; link = f"cubehost://control?v=1&k={k}&n=x&r=full"
    for vez in ("con el servidor encendido", "encendiéndolo de lejos"):
        print("--- a distancia,", vez, flush=True)
        r = subprocess.run([sys.executable, ".github/test/control.py", "probar", link], capture_output=True, text=True, timeout=1500).stdout; print(r[:6000], flush=True)
        for l in r.splitlines():
            if l.startswith("FALLA"): fails.append("a distancia: " + l[:160])
        shot("despues_de_controlar")
    S = control.Servidor(); d.press("back")
    subprocess.run(["adb", "shell", f"am start -a android.intent.action.VIEW -d '{S.enlace}' {PKG}"]); check(wait("Conectar", 15), "el enlace abre la app"); shot("enlace"); tap("Conectar", 1)
    check(wait("Conectado a distancia", 40), "se conecta al otro aparato"); shot("remoto_inicio"); tap("Iniciar servidor"); check(wait("En línea", 30), "enciende el otro aparato"); time.sleep(5); top(); shot("remoto_en_linea"); swipe(); shot("remoto_en_linea_2")
    home(); d(description="Consola").click_exists(3); time.sleep(1.5); e = d(className="android.widget.EditText"); e.click(); e.set_text("list"); d(description="Enviar").click(); check(wait("players online", 12), "la consola del otro aparato contesta"); shot("remoto_consola"); d.press("back")
    home(); d(description="Jugadores").click_exists(3); time.sleep(2); shot("remoto_jugadores"); home(); d(description="Plugins").click_exists(3); time.sleep(1.5); shot("remoto_plugins"); home(); d(description="Más").click_exists(3); time.sleep(1.5); shot("remoto_mas")
    home(); tap("Detener"); time.sleep(6); check(("apa", "") in S.ordenes, "apaga el otro aparato"); print(S.ordenes); tap("Salir", 3); time.sleep(2); shot("de_regreso"); check(not has("Conectado a distancia"), "regresa a este teléfono")
    crash = sh("logcat -d -b crash | tail -40"); check(PKG not in crash, "la app no se cerró sola"); print(crash[-3000:])
    print("\n".join(["FALLAS:"] + fails)); sys.exit(1 if fails else 0)

def section(name):
    def deco(f):
        print("=====", name, flush=True)
        try: f()
        except Exception as e:
            print("FALLA excepción en", name, repr(e)[:300], flush=True); fails.append(f"excepción en {name}")
            try: shot("excepcion")
            except Exception: pass
        return f
    return deco

@section('Con el servidor apagado')
def _():
    home(); shot("inicio"); swipe(); shot("inicio_2"); swipe(); swipe(); shot("inicio_atajos")
    for name, title in [("Forja", "Objetos, encantamientos"), ("Mundo", "Control del mundo"), ("Reglas", "Reglas del juego"), ("Conectar", "Formas"), ("Protección", "Anti-destrozos")]:
        home(); tap(name)
        inside = wait(title, 6)
        back()
        check(inside and (has("ACCIONES RÁPIDAS") or has("ATAJOS")), f"atrás desde {name} regresa a Inicio donde estaba")

@section('Instalar plugins de protección')
def _():
    home(); tap("Protección"); time.sleep(1); shot("proteccion_antes")
    for plug in ["Historial y deshacer", "Comandos de admin"]:
        top(); tap(plug); time.sleep(1)
        if plug.startswith("Historial"): shot("proteccion_ventana")
        d(textStartsWith="Instalar").click_exists(3); time.sleep(25); back(); time.sleep(1)
    shot("proteccion_instalado"); back()

    # Jugadores que "entraron antes"
    sh(f"""echo '[{{"name":".LaloCF","uuid":"00000000-0000-0000-0009-01f1a2b3c4d5","expiresOn":"2027-01-01 00:00:00 +0000"}},{{"name":"Steve_Prueba","uuid":"8667ba71-b85a-4004-af54-457a9734eed7","expiresOn":"2027-01-01 00:00:00 +0000"}}]' > {srv}/usercache.json; chown {uid}:{uid} {srv}/usercache.json""")

    if not start_server(900): print(sh(f"tail -80 {srv}/logs/latest.log"))
    shot("en_linea")
    print(sh(f"grep -iE 'coreprotect|sqlite|duckdb|WARN|ERROR' {srv}/logs/latest.log | head -40"))

def go_tab(name):
    home(); d(description=name).click_exists(3); time.sleep(1.5)

def cmd(c, w=2.0):
    e = d(className="android.widget.EditText")
    e.click(); time.sleep(0.3); e.set_text(c); time.sleep(0.3)
    d(description="Enviar").click(); time.sleep(w)

@section('Consola')
def _():
    go_tab("Consola"); shot("consola")
    for c in ["forceload add 0 0 64 64", "fill 20 100 20 28 106 28 minecraft:stone", "fill 23 102 23 25 104 25 minecraft:air",
              "summon minecraft:creeper 24 102 24 {ignited:1b,Fuse:5s,ExplosionRadius:4b}", "comando_que_no_existe", "geyser version"]:
        cmd(c)
    d.press("back"); time.sleep(1)
    if not has("Problemas"): go_tab("Consola")
    shot("consola_comandos"); tap("Problemas", 1); shot("problemas")
    for t in ["comando no se entendió", "Se aceptan", "Advertencia", "error"]:
        if d(textContains=t).exists: d(textContains=t).click(); time.sleep(1); shot("problema_abierto"); d(text="Ver en la consola").click_exists(2); time.sleep(1.5); shot("linea_marcada"); break

@section('Protección funcionando')
def _():
    home(); tap("Protección"); time.sleep(6); shot("proteccion_encendido")
    check(has("Funcionando"), "CoreProtect sale como Funcionando")
    tap("Historial y deshacer"); time.sleep(1.5); shot("coreprotect")
    tap("Explosiones", 6); time.sleep(8); shot("coreprotect_explosiones")
    check(has("Creeper"), "CoreProtect contesta quién explotó")
    back(); time.sleep(1); back()

def tour(name, extra=0, tag=None):
    shot(tag or re.sub(r"\W+", "_", name.lower()))
    for i in range(extra): swipe(); shot(f"{tag or name}_{i+2}")

@section('Todas las pantallas 1')
def _():
    home(); swipe(); swipe(); swipe(); shot("acciones_encendido")

@section('Todas las pantallas 2')
def _():
    home(); tap("Mundo"); tour("mundo", 6)
    top(); tap("¿Qué buscas?"); shot("mundo_lugares"); tap("Aldea", 2); time.sleep(12)
    shot("mundo_aldea"); check(has("bloques") or has("No se encontró"), "Buscar lugares contesta"); back()

@section('Todas las pantallas 3')
def _():
    home(); tap("Forja"); tour("forja", 2); top()
    for f, k in [("1. El objeto", "objeto"), ("2. Encantamientos", "encantamientos"), ("3. Poderes extra", "poderes"), ("4. Nombre", "nombre")]:
        tap(f); shot("forja_" + k)
        if k == "encantamientos": tap("Todos los que van", 2); time.sleep(0.5); shot("forja_encantados")
        d(description="Cerrar").click_exists(2); time.sleep(1); top()
    shot("forja_lista"); tap("Kits", 1); shot("forja_kits"); tap("Dios roto", 3, False); shot("forja_kit"); back(); tap("Efectos", 1); shot("forja_efectos"); back()

@section('Todas las pantallas 4')
def _():
    home(); tap("PvP"); tour("pvp", 4); top(); tap("Kit de la ronda"); shot("pvp_kits"); back(); back()
    for t, x in [("Comandos", 1), ("Reglas", 2), ("Webs", 1), ("Terrenos", 1), ("Convertir", 1), ("Respaldos", 1), ("Propiedades", 2), ("Archivos", 0), ("Conectar", 2), ("Revisar", 1)]:
        home(); tap(t); time.sleep(1.5); tour(t, x)

@section('Todas las pantallas 5')
def _():
    home(); tap("Energía"); tour("energia", 2)

@section('Todas las pantallas 6')
def _():
    go_tab("Más"); tour("mas", 2); top(); swipe(); swipe(); tap("Ajustes"); shot("ajustes")
    for t in ["Automático", "Nombre e icono", "Ajuste fino", "Opciones de Bedrock", "Control en la misma red", "Horario", "Encendido y Bedrock", "Minecraft y Java", "Actualizaciones y respaldos", "Permisos del teléfono", "Acerca de", "Apariencia"]:
        tap(t); tour("ajustes_" + t, 0); back()
    check(has("Elige qué quieres cambiar"), "atrás dentro de Ajustes regresa a Ajustes")

@section('Todas las pantallas 7')
def _():
    go_tab("Plugins"); shot("plugins")

@section('Todas las pantallas 8')
def _():
    go_tab("Jugadores"); shot("jugadores"); tap(".LaloCF"); time.sleep(1.5); shot("ficha")
    for t in ["Mover", "Objetos", "Control", "Diversión", "Skin y admin"]:
        top(); tap(t, 2); time.sleep(0.8); shot("ficha_" + t)
    top(); tap("Objetos", 2); tap("Dar un kit"); inside = wait("Forja", 5); back()
    check(inside and d(textContains="no está conectado").exists, "atrás desde la Forja regresa a la ficha del jugador")
    back(); check(has("Entraron antes".upper()) or has("Nadie conectado"), "atrás desde la ficha regresa a Jugadores")

@section('Tema claro')
def _():
    # Tema claro
    home(); go_tab("Más"); swipe(); swipe(); tap("Ajustes"); tap("Apariencia"); tap("Claro", 3); shot("claro_apariencia")
    home(); shot("claro_inicio"); swipe(); swipe(); shot("claro_atajos"); home(); tap("Forja"); shot("claro_forja")

crash = sh("logcat -d -b crash | tail -40")
check("com.lalocf.cubehost" not in crash, "la app no se cerró sola"); print(crash[-3000:])
print("\n".join(["FALLAS:"] + fails))
sys.exit(1 if fails else 0)
