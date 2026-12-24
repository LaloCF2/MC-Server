import SwiftUI
import Combine

struct Player: Identifiable, Hashable {
    let name: String; let since: Date
    var id: String { name }
    var bedrock: Bool { name.hasPrefix(".") || name.hasPrefix("*") }
}

/// El servidor: el de este iPhone (con jailbreak) o uno remoto al que se le mandan comandos.
@MainActor final class Server: ObservableObject {
    static let shared = Server()
    enum State: String {
        case off, starting, on, stopping, failed
        var name: String { [.off: "Apagado", .starting: "Encendiendo", .on: "En línea", .stopping: "Apagando", .failed: "Se detuvo"][self]! }
        var color: Color { [.off: .gray, .starting: .orange, .on: .green, .stopping: .orange, .failed: .red][self]! }
    }
    @Published private(set) var state: State = .off
    @Published private(set) var lines: [LogLine] = []
    @Published private(set) var players: [Player] = []
    @Published private(set) var stage = ""
    @Published private(set) var stuck = false
    @Published private(set) var tps: Double?
    @Published private(set) var ramMB = 0.0
    @Published private(set) var cpu = 0.0
    @Published private(set) var started: Date?
    @Published private(set) var bedrock = false
    @Published private(set) var maxPlayers = 10
    @Published private(set) var loadedPlugins: Set<String>?
    @Published var error: String?

    var remote: Bool { Prefs.shared.c.mode == .remote }
    /// Remoto por internet (control a distancia). El otro modo remoto es RCON, en la misma red.
    var far: Bool { remote && !Prefs.shared.c.far.isEmpty }
    var active: Bool { state != .off && state != .failed }
    var online: Bool { state == .on }
    let maxLines = 1500
    private static let cutTest = ProcessInfo.processInfo.environment["CUBE_CORTAR"] == "1"

    private var pid: pid_t = 0
    private var inFd: Int32 = -1
    private var offset: UInt64 = 0
    private var tail = Data()
    private var loop: Task<Void, Never>?
    private var ids = 0, nums = 0
    private var stackLevel: Level?
    private var lastLine = Date()
    private var tries = 0, crashes: [Date] = [], wantOff = false
    private var heapCut = 0, kills = 0, peakMB = 0.0, bornAt = Date()
    private(set) var lastDeath = ""
    private var lastCpu: (UInt64, Date)?
    private var listeners: [UUID: (String) -> Void] = [:]
    private var muteTps = Date.distantPast
    private var brokenWorld = false, repaired = false, cooling = false
    private var emptySince: Date?
    private var rcon: Rcon?

    // MARK: Encender y apagar

    func problem() -> String? {
        if !Unlock.shared.full { return Unlock.shared.reason }
        if !Paths.exists(Paths.paper) { return "Falta Paper. Descárgalo en Ajustes → Descargas." }
        if !Prefs.shared.c.eula { return "Falta aceptar el EULA de Minecraft." }
        return nil
    }

    func toggle() { active ? stop() : start() }

    func start() {
        guard !active else { return }
        if far { FarLink.shared.start(); FarLink.shared.order("enc", "Encendiendo…", "bolt.fill"); return }
        if remote { connect(); return }
        if let p = problem() { error = p; Haptic.warn(); return }
        tries = 0; heapCut = 0; kills = 0; repaired = false; lastDeath = ""
        Keep.shared.ask()
        guard Prefs.shared.c.openDoor else { begin(); return }
        // El puerto se pide antes: Geyser necesita saber la dirección al encender
        state = .starting; wantOff = false; stage = "Abriendo el puerto del módem"
        Task { await Join.shared.openDoor(); if state == .starting, !wantOff, pid == 0 { begin() } }
    }

    private func begin() {
        state = .starting; wantOff = false; stage = "Preparando archivos"; stuck = false; brokenWorld = false; cooling = false; emptySince = nil
        Keep.shared.on()
        lines = []; nums = 0; stackLevel = nil; players = []; tps = nil; bedrock = false; loadedPlugins = nil; Doctor.shared.clear()
        let c = Prefs.shared.c, power = c.power
        if let m = WorldGuard.beforeStart() { system(m); Hud.shared.show("Se vuelve a crear el mundo", "wrench.and.screwdriver.fill", .blue) }
        try? "# Aceptado desde CubeHost\neula=true\n".write(to: Paths.server.appendingPathComponent("eula.txt"), atomically: true, encoding: .utf8)
        Properties.defaults(motd: "§aServidor de CubeHost", players: Phone.ramMB < 3500 ? 5 : 10, view: power.view, sim: power.sim)
        if !c.listChecked {
            Prefs.shared.c.listChecked = true
            var p = Properties()
            let who = (try? Data(contentsOf: Paths.server.appendingPathComponent("whitelist.json"))).flatMap { try? JSONSerialization.jsonObject(with: $0) as? [Any] } ?? []
            // Minecraft 26.3 la trae encendida de fábrica y así no entraría nadie
            if p["white-list"] == "true", who.isEmpty { p["white-list"] = "false"; p.save(); system("Minecraft había encendido la lista blanca sin nadie permitido: se apagó para que puedan entrar tus amigos.") }
        }
        Join.shared.reset()
        maxPlayers = Int(Properties()["max-players"] ?? "") ?? 10
        tune(power, port: c.bedrockPort)
        if let m = Skins.sync() { system(m) }
        for n in Pending.apply() { system("Actualización aplicada: \(n)") }
        let heap = max(512, Prefs.shared.heap - heapCut)
        var args = ["-Djava.io.tmpdir=\(Paths.tmp.path)", "-Duser.home=\(Paths.server.path)", "-Dfile.encoding=UTF-8", "-Dterminal.jline=false", "-Dterminal.ansi=false", "-Dpaper.disableChannelLimit=true", "-Dpaper.disableMigrationDelay=true",
                    "-Duser.language=en", "-Duser.country=US", "-Djava.awt.headless=true", "-Djava.library.path=\(Paths.natives.path)",
                    "-Xms\(min(256, heap))M", "-Xmx\(heap)M", "-Xss1M", "-XX:+UseSerialGC", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30", "-XX:MaxDirectMemorySize=\(Phone.small ? 112 : 160)m",
                    "-XX:+UnlockExperimentalVMOptions", "-XX:+DisablePrimordialThreadGuardPages",
                    "-Duser.timezone=\(TimeZone.current.identifier)", "-Dio.netty.allocator.numDirectArenas=1", "-Dio.netty.allocator.numHeapArenas=1", "-Dio.netty.allocator.maxOrder=9"]
        let rtc = Paths.natives.appendingPathComponent("libdatachannel-java.dylib"), sql = Paths.natives.appendingPathComponent("libsqlitejdbc.dylib")
        if Paths.exists(rtc) { args.append("-Dlibdatachannel.native.datachannel-java.path=\(rtc.path)") }
        if Paths.exists(sql) { args += ["-Dorg.sqlite.lib.path=\(Paths.natives.path)", "-Dorg.sqlite.lib.name=libsqlitejdbc.dylib"] }
        if Phone.small || power.real == .saver { args += ["-XX:TieredStopAtLevel=1", "-XX:ReservedCodeCacheSize=64m"] }
        args += c.extraJava.split(separator: " ").map(String.init)
        if let n = power.cpus, n < Phone.cores { args.append("-XX:ActiveProcessorCount=\(n)") }
        args += ["-cp", Paths.java.appendingPathComponent("arranque.jar").path + ":" + Paths.paper.path, "Arranque", "--nogui"]
        system("Encendiendo con Java 25 y \(heap) MB de RAM (modo \(power.real.name))…")
        do { try spawn([Paths.java.path, "\(Phone.ramMB)"] + args) } catch {
            state = .failed; stage = ""; Keep.shared.off(); self.error = error.localizedDescription; system(error.localizedDescription, .error); return
        }
        started = Date(); bornAt = Date(); peakMB = 0; lastLine = Date(); stage = "Abriendo Java"
        run()
    }

    private func tune(_ p: Power, port: Int) {
        let b = Paths.server.appendingPathComponent("bukkit.yml"), s = Paths.server.appendingPathComponent("spigot.yml")
        let f = Prefs.shared.c.fine
        Yaml.set(b, "spawn-limits.monsters", "\(f.on ? f.monsters : p.monsters)")
        Yaml.set(b, "spawn-limits.animals", "\(f.on ? f.animals : p.real == .saver ? 6 : 8)")
        var props = Properties()
        if props.exists {
            let pause = Prefs.shared.c.pauseEmpty ? "60" : "-1"
            var dirty = props["pause-when-empty-seconds"] != pause; props["pause-when-empty-seconds"] = pause
            if f.on, props["view-distance"] != "\(f.view)" || props["simulation-distance"] != "\(f.sim)" { props["view-distance"] = "\(f.view)"; props["simulation-distance"] = "\(f.sim)"; dirty = true }
            if dirty { props.save() }
        }
        Yaml.set(b, "ticks-per.monster-spawns", p.real == .saver ? "6" : p.real == .max ? "1" : "2")
        Yaml.set(s, "world-settings.default.mob-spawn-range", f.on ? "\(f.range)" : p.real == .saver ? "3" : "5")
        Yaml.set(Paths.server.appendingPathComponent("config/paper-global.yml"), "spark.enabled", "false")
        let g = Paths.plugins.appendingPathComponent("Geyser-Spigot/config.yml")
        Yaml.set(g, "bedrock.port", "\(port)"); Yaml.set(g, "bedrock.address", "0.0.0.0")
        if Paths.exists(Paths.plugins.appendingPathComponent("floodgate-spigot.jar")) { Yaml.set(g, "remote.auth-type", "floodgate"); Yaml.set(g, "java.auth-type", "floodgate") }
        Yaml.set(g, "command-suggestions", "false"); Yaml.set(g, "gameplay.command-suggestions", "false")
        Join.shared.patch(g)
        // CoreProtect guarda con DuckDB, que no existe para iPhone. Con SQLite sí funciona
        if Plugins.has("coreprotect") {
            let f = Paths.plugins.appendingPathComponent("CoreProtect/config.yml")
            if !Paths.exists(f) {
                try? Paths.fm.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
                try? "database-type: sqlite\n".write(to: f, atomically: true, encoding: .utf8)
            } else if Yaml.get(f, "database-type") == "duckdb" { Yaml.set(f, "database-type", "sqlite") }
        }
    }

    private func spawn(_ argv: [String]) throws {
        unlink(Paths.input.path)
        guard mkfifo(Paths.input.path, 0o600) == 0 else { throw Fail("No se pudo crear la entrada de comandos (\(errno))") }
        try? Data().write(to: Paths.log)
        offset = 0; tail = Data()
        var fa: posix_spawn_file_actions_t?, at: posix_spawnattr_t?
        posix_spawn_file_actions_init(&fa); posix_spawnattr_init(&at)
        defer { posix_spawn_file_actions_destroy(&fa); posix_spawnattr_destroy(&at) }
        posix_spawn_file_actions_addopen(&fa, 0, Paths.input.path, O_RDWR, 0)
        posix_spawn_file_actions_addopen(&fa, 1, Paths.log.path, O_WRONLY | O_APPEND | O_CREAT, 0o644)
        posix_spawn_file_actions_adddup2(&fa, 1, 2)
        // Sesión propia: si iOS duerme o cierra la app, el servidor no se va con ella
        posix_spawnattr_setflags(&at, Int16(0x0400 | POSIX_SPAWN_CLOEXEC_DEFAULT))
        let cmd = Paths.launcher
        var args: [UnsafeMutablePointer<CChar>?] = (cmd + argv).map { strdup($0) } + [nil]
        var env = ProcessInfo.processInfo.environment
        env["CUBE_CWD"] = Paths.server.path; env["HOME"] = Paths.server.path; env["TMPDIR"] = Paths.tmp.path; env["TERM"] = "dumb"; env["LANG"] = "C.UTF-8"
        var envp: [UnsafeMutablePointer<CChar>?] = env.map { strdup("\($0.key)=\($0.value)") } + [nil]
        defer { args.forEach { free($0) }; envp.forEach { free($0) } }
        var p: pid_t = 0
        let r = posix_spawn(&p, cmd[0], &fa, &at, &args, &envp)
        guard r == 0 else { throw Fail("iOS no dejó abrir Java: \(String(cString: strerror(r))).") }
        pid = p
        try? "\(p)".write(to: Paths.pid, atomically: true, encoding: .utf8)
        inFd = open(Paths.input.path, O_RDWR | O_NONBLOCK)
    }

    /// Si la app se cerró pero el servidor siguió vivo, se vuelve a conectar a él.
    func reattach() {
        guard !active, !remote, let s = try? String(contentsOf: Paths.pid, encoding: .utf8), let p = pid_t(s.trimmed), p > 0, Self.isOurs(p) else { return }
        pid = p; inFd = open(Paths.input.path, O_RDWR | O_NONBLOCK); offset = 0; tail = Data(); nums = 0
        state = .starting; started = Date(); lastLine = Date(); stage = "Reconectando"
        run()
        if Prefs.shared.c.openDoor { Task { await Join.shared.openDoor(quiet: true) } }
    }
    private static func isOurs(_ p: pid_t) -> Bool {
        var mib: [Int32] = [CTL_KERN, KERN_PROC, KERN_PROC_PID, p], info = kinfo_proc(), size = MemoryLayout<kinfo_proc>.stride
        guard p != getpid(), sysctl(&mib, 4, &info, &size, nil, 0) == 0, size > 0 else { return false }
        return ["cubejava", "CubeHost"].contains(withUnsafeBytes(of: &info.kp_proc.p_comm) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) })
    }

    func stop() {
        guard active else { return }
        if far { FarLink.shared.order("apa", "Guardando y apagando…", "power"); return }
        wantOff = true
        if remote { rconClose(); state = .off; return }
        // Entre un intento y otro no hay proceso que cerrar
        if pid <= 0 { loop?.cancel(); state = .off; stage = ""; Keep.shared.off(); system("Servidor apagado"); return }
        if state == .starting && !lines.contains(where: { $0.text.contains("Starting minecraft server") }) { kill(pid, SIGKILL); return }
        // Si apenas está encendiendo no hay partida que guardar: se espera poco
        let grace: UInt64 = state == .starting ? 8 : 60
        state = .stopping; stage = "Guardando el mundo"
        write("stop")
        let p = pid
        Task { try? await Task.sleep(nanoseconds: grace * 1_000_000_000); if state == .stopping, pid == p { system("Tardó demasiado: se cerró a la fuerza", .warn); kill(p, SIGKILL) } }
    }
    func restart() {
        guard active else { start(); return }
        if far { FarLink.shared.order("rei", "Reiniciando…", "arrow.clockwise"); return }
        stop()
        Task { for _ in 0..<120 { try? await Task.sleep(nanoseconds: 500_000_000); if !active { break } }; start() }
    }

    // MARK: Vigilancia

    private func run() {
        loop?.cancel()
        loop = Task {
            var n = 0
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 250_000_000)
                n += 1
                pump()
                if n % 8 == 0 { usage() }
                if n % 20 == 0 { watch(); care(); Auto.shared.tick() }
                if n % 120 == 60, state == .on { muteTps = Date().addingTimeInterval(3); write("tps") }
                if n % 14400 == 14399 { await Worlds.autoBackup() }
                var st: Int32 = 0
                let r = waitpid(pid, &st, WNOHANG)
                if r == pid || (r == -1 && kill(pid, 0) != 0) { pump(); exited(r == pid ? Int(cube_exited(st)) : 0); return }
            }
        }
    }

    private func pump() {
        guard let h = try? FileHandle(forReadingFrom: Paths.log) else { return }
        defer { try? h.close() }
        try? h.seek(toOffset: offset)
        guard let d = try? h.readToEnd(), !d.isEmpty else { return }
        offset += UInt64(d.count)
        tail.append(d)
        var new: [LogLine] = []
        while let i = tail.firstIndex(of: 10) {
            let s = String(decoding: tail[tail.startIndex..<i], as: UTF8.self).replacing(rx: "\u{1B}\\[[;\\d?]*[A-Za-z]", with: "").replacingOccurrences(of: "\r", with: "")
            tail.removeSubrange(tail.startIndex...i)
            if let l = handle(s) { new.append(l) }
        }
        if !new.isEmpty { push(new) }
    }
    private func push(_ n: [LogLine]) {
        var a = lines + n
        if a.count > maxLines { a.removeFirst(a.count - maxLines) }
        lines = a
    }
    func system(_ t: String, _ l: Level = .system) { ids += 1; nums += 1; push([LogLine(id: ids, num: nums, text: t, level: l)]) }

    private func handle(_ s: String) -> LogLine? {
        // Desde Minecraft 26.3 los mensajes del juego (entradas, salidas, respuestas) traen "System chat: " adelante
        let line = s.trimmingCharacters(in: .newlines).replacingOccurrences(of: "]: System chat: ", with: "]: ")
        // iOS mete sus propios avisos en la salida del servidor; no son de Minecraft
        if line.trimmed.isEmpty || line.has("^\\d{4}-\\d\\d-\\d\\d [\\d:.+-]+ \\w+\\[\\d+:\\w+]") { return nil }
        lastLine = Date()
        listeners.values.forEach { $0(line) }
        track(line)
        if Date() < muteTps, line.contains("TPS from last") { return nil }
        // Lo que el otro aparato pregunta por su cuenta no llena la consola
        if hush > 0, line.has("entity data|No entity was found|gamerule|TPS from last|The time is|Timeline |The difficulty is|players online") { return nil }
        let lv = line.match("^\\[\\d{2}:\\d{2}:\\d{2} (INFO|WARN|ERROR|FATAL|DEBUG)]")?[1]
        if let v = lv { stackLevel = v == "WARN" ? .warn : v == "ERROR" || v == "FATAL" ? .error : nil }
        let level: Level = lv == nil && stackLevel != nil && Doctor.isTrace(line) ? stackLevel! : lv == "WARN" ? .warn : lv == "ERROR" || lv == "FATAL" ? .error : line.contains("[Geyser") || line.contains("[floodgate") ? .bedrock : .info
        ids += 1; nums += 1
        let l = LogLine(id: ids, num: nums, text: line, level: level)
        Doctor.shared.feed(l)
        return l
    }

    private func track(_ l: String) {
        if state == .starting {
            if let m = l.match("Preparing spawn area: (\\d+)%") { stage = "Preparando el mundo \(m[1]) %" }
            else if l.contains("Downloading ") { stage = "Descargando archivos de Minecraft" }
            else if l.contains("Applying patches") { stage = "Preparando Paper (solo la primera vez)" }
            else if l.contains("emapp") { stage = "Adaptando plugins (solo la primera vez)" }
            else if l.contains("Starting org.bukkit") || l.contains("Loading libraries") { stage = "Abriendo Paper" }
            else if let m = l.match("(?:Loading server plugin|Enabling) (\\S+)") { stage = "Cargando \(m[1])" }
            else if l.contains("Preparing level") || l.contains("Preparing start region") { stage = "Abriendo el mundo" }
            else if l.contains("Starting minecraft server") { stage = "Encendiendo Minecraft" }
        }
        if l.contains("world gen settings file for dimension") { brokenWorld = true }
        // Solo para la prueba automática: corta el servidor justo mientras se crea el mundo
        if Self.cutTest, l.contains("Selecting spawn point"), l.contains("the_nether") { wantOff = true; kill(pid, SIGKILL) }
        if let m = l.match("Starting minecraft server version (\\S+)") { Mc.version = m[1] }
        if state == .starting, l.has("]: Done \\(") || (stage == "Reconectando" && l.contains("joined the game")) {
            let back = stage == "Reconectando"
            state = .on; stuck = false; stage = ""; tries = 0; Haptic.ok(); Hud.shared.show("Servidor en línea", "bolt.fill")
            WorldGuard.finished(); Auto.shared.reset(started: !back); Keep.shared.tell("Servidor en línea", "Ya pueden entrar tus amigos.")
        }
        if l.has("Started Geyser on|signaling started on|Registered with the external signaling") { bedrock = true }
        if !remote { Join.shared.line(l) }
        if let m = l.match("]: ([^\\s\\[]+) joined the game") { joined(m[1]) }
        if let m = l.match("]: ([^\\s\\[]+) left the game") { Visits.shared.left(m[1]); players.removeAll { $0.name == m[1] }; if Prefs.shared.c.notify { Keep.shared.tell("\(m[1]) salió", "Quedan \(players.count) jugando.") } }
        if let m = l.match("TPS from last 1m, 5m, 15m: [^\\d]*([\\d.]+)") { tps = Double(m[1]) }
    }
    private func joined(_ n: String) {
        if !remote { Visits.shared.joined(n) }
        if !players.contains(where: { $0.name == n }) { players.append(Player(name: n, since: Date())); if !remote { Hud.shared.show("\(n) entró", "person.fill.badge.plus", .blue) }; if Prefs.shared.c.notify { Keep.shared.tell("\(n) entró", "Hay \(players.count) jugando.") }; Auto.shared.joined(n); if !remote, Prefs.shared.c.skinOnJoin, n.hasPrefix(".") { Task { try? await Task.sleep(nanoseconds: 9_000_000_000); Skins.shared.refresh(n, quiet: true); Skins.shared.reload() } } }
        if !Prefs.shared.c.knownPlayers.contains(n) { Prefs.shared.c.knownPlayers.append(n) }
    }

    private func usage() {
        var m: UInt64 = 0, c: UInt64 = 0
        guard cube_usage(pid, &m, &c) == 0 else { return }
        ramMB = Double(m) / 1_048_576; peakMB = max(peakMB, ramMB)
        var tb = mach_timebase_info_data_t(); mach_timebase_info(&tb)
        let ns = c * UInt64(tb.numer) / UInt64(tb.denom), now = Date()
        if let l = lastCpu, ns >= l.0 { cpu = Double(ns - l.0) / 1e9 / max(0.1, now.timeIntervalSince(l.1)) / Double(Phone.cores) * 100 }
        lastCpu = (ns, now)
    }

    /// Cuida el teléfono: baja el ritmo con calor y se apaga si nadie juega.
    private func care() {
        guard state == .on else { return }
        let c = Prefs.shared.c, hot = ProcessInfo.processInfo.thermalState
        if c.heatGuard, !cooling, hot == .serious || hot == .critical {
            cooling = true; write("tick rate 14"); system("El iPhone está muy caliente: el juego va un poco más lento hasta que se enfríe.", .warn)
        } else if cooling, hot == .nominal || hot == .fair { cooling = false; write("tick rate 20"); system("Ya se enfrió: velocidad normal otra vez.") }
        if c.idleStopMin > 0, players.isEmpty {
            let t = emptySince ?? Date(); emptySince = t
            if Date().timeIntervalSince(t) > Double(c.idleStopMin) * 60 { system("Nadie jugó en \(c.idleStopMin) min: se apaga para ahorrar batería"); emptySince = nil; stop() }
        } else { emptySince = nil }
    }

    /// Nunca se queda "Encendiendo" para siempre: si no avanza, intenta una vez más con menos RAM y luego se detiene.
    private func watch() {
        guard state == .starting else { return }
        let quiet = Date().timeIntervalSince(lastLine), total = Date().timeIntervalSince(started ?? Date())
        stuck = quiet > 120
        if quiet > 300 || total > 1200 {
            tries += 1
            system("Se atoró en \"\(stage)\". " + (tries < 2 ? "Se intenta otra vez con menos RAM…" : "Ya no se intenta solo: cierra otras apps o usa el modo Fresco."), .error)
            if tries < 2 { heapCut += 256 }
            kill(pid, SIGKILL)
        }
    }

    private func exited(_ code: Int) {
        let was = state
        if inFd >= 0 { close(inFd); inFd = -1 }
        try? Paths.fm.removeItem(at: Paths.pid)
        Visits.shared.closed(); Join.shared.reset()
        pid = 0; players = []; ramMB = 0; cpu = 0; tps = nil; bedrock = false; started = nil; lastCpu = nil; stuck = false; loadedPlugins = nil
        if wantOff || was == .stopping { Join.shared.closeDoor(); state = .off; stage = ""; Keep.shared.off(); system("Servidor apagado"); return }
        state = .failed; stage = ""
        system("El servidor se cerró (código \(code)).", .error)
        let born = bornAt, peak137 = Int(peakMB), gaveUp = code == 137 && !(was == .starting && kills < 2 && Prefs.shared.heap - heapCut > 512)
        if gaveUp { Task { note(await Death.why(born), peak137) } }
        if was == .starting {
            if brokenWorld, !repaired {
                repaired = true
                let m = WorldGuard.repair(); begin(); system(m); Hud.shared.show("Se reparó el mundo y se enciende otra vez", "wrench.and.screwdriver.fill", .blue); NSLog("REPARADO %@", m); return
            }
            if tries == 1 { begin(); return }
            // 137: iOS lo cerró de golpe. Se busca la causa en sus informes y se intenta con menos RAM
            if code == 137, kills < 2, Prefs.shared.heap - heapCut > 512 {
                kills += 1; heapCut += kills == 1 ? 256 : 128
                let peak = Int(peakMB)
                state = .starting; stage = "Buscando por qué iOS lo cerró"
                Task { let why = await Death.why(born); guard state == .starting, !wantOff else { return }; begin(); note(why, peak); system("iOS cerró el servidor: se intenta otra vez con menos RAM.", .warn) }
                return
            }
            Keep.shared.off(); Keep.shared.tell("El servidor no encendió", "Abre CubeHost para ver la causa.")
            error = code == 77 ? Unlock.shared.reason : Doctor.shared.bad > 0 ? "No pudo encender. En Consola → Problemas está la causa." : "No pudo encender. Lo último que dijo está en Consola."
            return
        }
        crashes = crashes.filter { Date().timeIntervalSince($0) < 900 } + [Date()]
        if Prefs.shared.c.autoRestart, crashes.count <= 3 {
            system("Se enciende solo en 5 segundos…")
            Task { try? await Task.sleep(nanoseconds: 5_000_000_000); if state == .failed { begin() } }
        } else { Keep.shared.off(); Keep.shared.tell("El servidor se detuvo", "Abre CubeHost para ver la causa.") }
    }

    /// Deja escrito por qué iOS cerró el servidor, en la consola y en Problemas.
    private func note(_ why: Death.Cause, _ peak: Int) {
        lastDeath = why.title + (peak > 0 ? " (llegó a usar \(peak) MB)" : "")
        system("Causa según iOS: \(lastDeath)", .error)
        Doctor.shared.report(why.title, why.meaning + (peak > 0 ? " El servidor llegó a usar \(peak) MB de \(Phone.ramMB) MB." : ""), why.solution, fix: why.memory ? "RAM" : "NONE", line: nums, id: ids)
    }

    // MARK: Comandos

    private func write(_ c: String) {
        guard inFd >= 0 else { return }
        let d = Array((c + "\n").utf8)
        _ = d.withUnsafeBytes { Darwin.write(inFd, $0.baseAddress, d.count) }
    }

    /// Manda comandos y avisa. Devuelve false si el servidor no está en línea.
    @discardableResult func run(_ cmds: [String], _ note: String? = nil) -> Bool {
        guard online else { Hud.shared.bad(remote ? "Conéctate primero" : "Enciende el servidor primero"); return false }
        Haptic.tap()
        for c in cmds { send(c) }
        if let n = note { Hud.shared.show(n) }
        return true
    }
    @discardableResult func run(_ c: String, _ note: String? = nil) -> Bool { run([c], note) }

    func send(_ c: String, echo: Bool = true) {
        let cmd = c.hasPrefix("/") ? String(c.dropFirst()) : c
        if echo, !far { system("> \(cmd)", .cmd) }
        if far { Task { _ = await FarLink.shared.command([cmd], 1.2, 0.3, echo: echo) } }
        else if remote { Task { for l in await rconRun(cmd) { system(l, .info) } } } else { write(cmd) }
    }

    /// Manda un comando y espera la respuesta.
    func ask(_ cmd: String, timeout: Double = 5, quiet: Double = 0.5, settle: Double = 0.35, until: ((String) -> Bool)? = nil) async -> [String] {
        guard online else { return [] }
        if far { return await FarLink.shared.command([cmd], timeout, until == nil ? quiet : timeout >= 15 ? 1.5 : 0.2, echo: false) }
        if remote { return await rconRun(cmd) }
        let id = UUID(); var out: [String] = []; var last = Date(), done = false; let t0 = Date()
        listeners[id] = { l in out.append(l); last = Date(); if until?(l) == true { done = true } }
        write(cmd)
        while Date().timeIntervalSince(t0) < timeout {
            try? await Task.sleep(nanoseconds: 60_000_000)
            let still = Date().timeIntervalSince(last)
            if done && still >= settle { break }
            if until == nil, !out.isEmpty, still > quiet { break }
        }
        listeners[id] = nil
        return out.map { $0.replacing(rx: "^\\[[^\\]]*]:?\\s*", with: "") }
    }

    /// Órdenes de otro aparato: junta lo que contesta el servidor hasta que se queda callado.
    func listen(_ cmds: [String], _ sec: Double, _ quiet: Double, echo: Bool) async -> [String] {
        guard online, !remote else { return [] }
        let id = UUID(); var out: [String] = [], last: Date?
        listeners[id] = { out.append($0); last = Date() }
        if !echo { hush += 1 }
        cmds.forEach { send($0, echo: echo) }
        let end = Date().addingTimeInterval(sec)
        while Date() < end { try? await Task.sleep(nanoseconds: 50_000_000); if let l = last, Date().timeIntervalSince(l) > quiet { break } }
        listeners[id] = nil
        if !echo { hush -= 1 }
        return Array(out.map { $0.replacing(rx: "^\\[[^\\]]*]:?\\s*", with: "") }.filter { !$0.trimmed.isEmpty }.prefix(200))
    }
    private var hush = 0

    // MARK: Servidor de otro aparato

    /// Todo en blanco al cambiar entre este iPhone y otro aparato.
    func blank() {
        guard pid == 0 else { return }
        rcon = nil; state = .off; stage = ""; lines = []; nums = 0; players = []; tps = nil; ramMB = 0; cpu = 0; started = nil; bedrock = false; loadedPlugins = nil; maxPlayers = 10; Doctor.shared.clear(); firstMirror = true
    }
    private var firstMirror = true
    /// Estado que manda el otro aparato.
    func mirror(_ o: [String: Any]) {
        guard far else { return }
        let st = State(rawValue: o["st"] as? String ?? "off") ?? .off, was = state
        if st == .starting, was != .starting { Doctor.shared.clear() }
        state = st; stage = o["stage"] as? String ?? ""; tps = o["tps"] as? Double; ramMB = Double(o["ram"] as? Int ?? 0); cpu = Double(o["cpu"] as? Int ?? 0)
        bedrock = o["bd"] as? Bool ?? false; maxPlayers = o["max"] as? Int ?? 10
        if let v = o["ver"] as? String, !v.isEmpty { Mc.version = v }
        let up = o["up"] as? Int ?? 0, t = up > 0 ? Date().addingTimeInterval(-Double(up)) : nil
        if t == nil || started == nil || abs(t!.timeIntervalSince(started!)) > 4 { started = t }
        let now = (o["pl"] as? [[Any]] ?? []).compactMap { p -> Player? in
            guard let n = p.first as? String else { return nil }
            return players.first { $0.name == n } ?? Player(name: n, since: Date().addingTimeInterval(-Double(p.count > 1 ? p[1] as? Int ?? 0 : 0)))
        }
        let new = now.filter { p in !players.contains { $0.name == p.name } }, gone = players.filter { p in !now.contains { $0.name == p.name } }
        if !new.isEmpty || !gone.isEmpty { players = now }
        for p in new where !Prefs.shared.c.knownPlayers.contains(p.name) { Prefs.shared.c.knownPlayers.append(p.name) }
        if !firstMirror {
            new.forEach { Hud.shared.show("\($0.name) entró", "person.fill.badge.plus", .blue) }
            if st == .on, was != .on { Haptic.ok(); Hud.shared.show("Servidor en línea", "bolt.fill") }
            if st == .failed, was != .failed { Hud.shared.bad("El servidor se detuvo") }
        }
        firstMirror = false
    }
    /// Pedazo nuevo de su consola.
    func mirror(_ ls: [[Any]]) {
        guard far else { return }
        push(ls.map { x in
            ids += 1
            let lv: Level = ["warn": .warn, "error": .error, "cmd": .cmd, "system": .system, "bedrock": .bedrock][x[2] as? String ?? ""] ?? .info
            let l = LogLine(id: ids, num: x[1] as? Int ?? ids, text: x[3] as? String ?? "", level: lv)
            Doctor.shared.feed(l); return l
        })
    }

    func refreshPlugins() async {
        let o = await ask("plugins", timeout: 6) { $0.contains(" - ") }
        let n = o.filter { $0.trimmed.hasPrefix("- ") || $0.contains(", ") }.flatMap { $0.trimmed.replacingOccurrences(of: "- ", with: "").components(separatedBy: ",") }.map { $0.trimmed.replacingOccurrences(of: "*", with: "") }
        if !n.isEmpty { loadedPlugins = Set(n.map { $0.lowercased() }) }
    }

    // MARK: Control remoto

    private func connect() {
        state = .starting; stage = "Conectando"; lines = []; nums = 0; players = []; started = Date()
        let r = Rcon(Prefs.shared.c.remote)
        rcon = r
        Task {
            do {
                try await r.connect()
                state = .on; stage = ""; Haptic.ok(); Hud.shared.show("Conectado", "antenna.radiowaves.left.and.right")
                system("Conectado a \(Prefs.shared.c.remote.host). Aquí salen las respuestas de tus comandos.")
                if let v = await rconRun("version").joined(separator: " ").match("MC: ([\\d.]+)") { Mc.version = v[1] }
                Auto.shared.reset(started: false)
                while state == .on, rcon === r { await poll(); Auto.shared.tick(); try? await Task.sleep(nanoseconds: 6_000_000_000) }
            } catch { if rcon === r { state = .failed; stage = ""; self.error = error.localizedDescription; Haptic.warn() } }
        }
    }
    private func rconClose() { let r = rcon; rcon = nil; players = []; started = nil; Task { await r?.close() } }
    private func poll() async {
        let t = await rconRun("list").joined(separator: " ")
        if let m = t.match("(\\d+) (?:of a max of|out of maximum) (\\d+)") {
            maxPlayers = Int(m[2]) ?? maxPlayers
            let names = (t.components(separatedBy: "online:").last ?? "").components(separatedBy: ",").map(\.trimmed).filter { !$0.isEmpty && !$0.contains(" ") }
            players.removeAll { !names.contains($0.name) }
            if Int(m[1]) != 0 { names.forEach(joined) }
        }
        if let m = (await rconRun("tps")).joined(separator: " ").match("15m: [^\\d]*([\\d.]+)") { tps = Double(m[1]) }
    }
    private func rconRun(_ c: String) async -> [String] {
        guard let r = rcon else { return [] }
        do { return try await r.run(c).replacing(rx: "§.", with: "").components(separatedBy: "\n").filter { !$0.trimmed.isEmpty } } catch {
            if rcon === r { rconClose(); state = .failed; self.error = "Se perdió la conexión con el servidor." }
            return []
        }
    }
}
