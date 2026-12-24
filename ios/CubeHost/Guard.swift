import SwiftUI
import AVFoundation
import UserNotifications

/// Cuida que un encendido cortado no deje el mundo inservible.
/// Paper guarda una ficha por dimensión; si se corta mientras crea el mundo faltan algunas y ya nunca lo puede abrir.
@MainActor enum WorldGuard {
    private static var name: String { Paths.world.lastPathComponent }
    private static func dim(_ d: String) -> URL { Paths.world.appendingPathComponent("dimensions/minecraft/\(d)") }
    private static func card(_ d: String) -> URL { dim(d).appendingPathComponent("data/minecraft/world_gen_settings.dat") }

    /// ¿Alguien ya jugó en este mundo?
    private static func played() -> Bool {
        ["players/data", "playerdata"].contains { !((try? Paths.fm.contentsOfDirectory(atPath: Paths.world.appendingPathComponent($0).path)) ?? []).isEmpty }
    }

    static func beforeStart() -> String? {
        if ProcessInfo.processInfo.environment["CUBE_SIN_MARCA"] == "1" { Prefs.shared.c.creating = [] }
        let n = name, there = Paths.exists(Paths.world.appendingPathComponent("level.dat")) || Paths.exists(Paths.world.appendingPathComponent("dimensions"))
        if there, Prefs.shared.c.creating.contains(n), !played() {
            again(keep: false)
            return "El encendido anterior se cortó mientras se creaba el mundo: se crea otra vez desde cero."
        }
        if !there, !Prefs.shared.c.creating.contains(n) { Prefs.shared.c.creating.append(n) }
        return nil
    }
    /// Recién creado, el mundo vive en la memoria: se guarda de una vez y solo entonces cuenta como terminado.
    static func finished() {
        let n = name
        guard Prefs.shared.c.creating.contains(n) else { return }
        Task { if await Server.shared.ask("save-all flush", timeout: 60, until: { $0.contains("Saved the game") }).contains(where: { $0.contains("Saved the game") }) { Prefs.shared.c.creating.removeAll { $0 == n } } }
    }

    /// Paper dijo que le falta la ficha de una dimensión.
    static func repair() -> String {
        if played() {
            guard Paths.exists(card("overworld")) else { return "El mundo tiene partidas guardadas y le faltan archivos. No se tocó nada: si no enciende, restaura un respaldo en Mundos y respaldos." }
            for d in ["the_nether", "the_end"] where !Paths.exists(card(d)) {
                try? Paths.fm.createDirectory(at: card(d).deletingLastPathComponent(), withIntermediateDirectories: true)
                try? Paths.fm.copyItem(at: card("overworld"), to: card(d))
            }
            return "Al mundo le faltaban archivos por un apagado a medias. Se repararon sin tocar lo que ya habían construido."
        }
        again(keep: true)
        if !Prefs.shared.c.creating.contains(name) { Prefs.shared.c.creating.append(name) }
        return "El mundo quedó a medias en un encendido anterior y nadie había jugado en él. Se crea uno nuevo; el otro quedó como \"\(name)_incompleto\"."
    }

    private static func again(keep: Bool) {
        let w = Paths.world
        var old = Paths.server.appendingPathComponent(name + "_incompleto"), i = 2
        while Paths.exists(old) { old = Paths.server.appendingPathComponent("\(name)_incompleto\(i)"); i += 1 }
        guard (try? Paths.fm.moveItem(at: w, to: old)) != nil else { return }
        // Los terrenos y estructuras que se instalaron se conservan
        let packs = old.appendingPathComponent("datapacks")
        if Paths.exists(packs) { try? Paths.fm.createDirectory(at: w, withIntermediateDirectories: true); try? Paths.fm.copyItem(at: packs, to: w.appendingPathComponent("datapacks")) }
        if !keep { try? Paths.fm.removeItem(at: old) }
    }
}

/// Mantiene viva la app con la pantalla apagada y manda avisos.
@MainActor final class Keep {
    static let shared = Keep()
    private var watching = false

    /// El audio de iOS puede tardar en contestar: nunca se toca desde el hilo de la pantalla.
    private final class Sound: @unchecked Sendable {
        private let q = DispatchQueue(label: "cubehost.silencio", qos: .utility)
        private var player: AVAudioPlayer?
        func on() {
            q.async {
                if self.player == nil {
                    try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.mixWithOthers])
                    self.player = try? AVAudioPlayer(data: Keep.silence)
                    self.player?.numberOfLoops = -1; self.player?.volume = 0
                }
                guard self.player?.isPlaying == false else { return }
                try? AVAudioSession.sharedInstance().setActive(true)
                self.player?.play()
            }
        }
        func off() { q.async { guard self.player != nil else { return }; self.player?.stop(); self.player = nil; try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation) } }
        func reset() { q.async { self.player = nil }; on() }
    }
    private let sound = Sound()

    /// iOS duerme las apps en segundo plano, menos las que suenan: se reproduce silencio mientras el servidor está encendido.
    func on(always: Bool = false) {
        guard always && Prefs.shared.c.background || Self.needed else { return }
        sound.on()
        guard !watching else { return }
        watching = true
        // Después de una llamada o alarma hay que volver a empezar
        for n in [AVAudioSession.interruptionNotification, AVAudioSession.mediaServicesWereResetNotification, UIApplication.didEnterBackgroundNotification] {
            NotificationCenter.default.addObserver(forName: n, object: nil, queue: .main) { _ in
                Task { @MainActor in
                    guard Keep.needed else { return }
                    if n == AVAudioSession.mediaServicesWereResetNotification { Keep.shared.sound.reset() } else { Keep.shared.sound.on() }
                }
            }
        }
    }
    func off() { if !Self.needed { sound.off() } }
    /// Con el servidor encendido, o esperando que otro aparato (o el horario) lo encienda.
    static var needed: Bool {
        let c = Prefs.shared.c, s = Server.shared
        return c.background && !s.remote && ([.starting, .on, .stopping].contains(s.state) || FarHost.shared.listening || c.plan.on)
    }

    nonisolated private static let silence: Data = {
        let rate: UInt32 = 8000, n = rate * 2
        var d = Data("RIFF".utf8)
        func p32(_ v: UInt32) { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        func p16(_ v: UInt16) { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        p32(36 + n * 2); d.append(Data("WAVEfmt ".utf8)); p32(16); p16(1); p16(1); p32(rate); p32(rate * 2); p16(2); p16(16)
        d.append(Data("data".utf8)); p32(n * 2); d.append(Data(count: Int(n * 2)))
        return d
    }()

    func ask() {
        #if !targetEnvironment(simulator)
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        #endif
    }
    /// Solo avisa cuando no estás viendo la app.
    func tell(_ title: String, _ text: String) {
        guard UIApplication.shared.applicationState != .active else { return }
        let c = UNMutableNotificationContent(); c.title = title; c.body = text; c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: UUID().uuidString, content: c, trigger: nil))
    }
}

/// Un solo archivo con todo lo necesario para encontrar una falla.
@MainActor enum Report {
    static func text() -> String {
        let s = Server.shared, c = Prefs.shared.c, p = Properties()
        var o = ["CubeHost \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") para iPhone", "\(Phone.name) · iOS \(UIDevice.current.systemVersion) · \(Phone.ramMB) MB de RAM · \(Phone.cores) núcleos · \(Unlock.shared.title)",
                 "Modo \(c.power.real.name) · RAM \(Prefs.shared.heap) MB · libre en disco \(bytes(Paths.free))", "Estado: \(s.state.name) \(s.stage)\(s.lastDeath.isEmpty ? "" : " · iOS lo cerró: " + s.lastDeath)", "Mundo: \(Paths.world.lastPathComponent) · visión \(p["view-distance"] ?? "?") · en creación: \(c.creating.joined(separator: ", "))",
                 AppCrash.last.isEmpty ? "" : "\n== La app se cerró sola\n\(AppCrash.last)", "", "== Instalado"]
        o += Plugins.shared.installed.map { "\($0.value.name): \($0.value.label)" }.sorted() + Plugins.shared.jars.map { "\($0.id)\($0.on ? "" : " (apagado)")" }
        o += ["", "== Problemas"] + Doctor.shared.worth.map { "[\($0.grade.name)] \($0.title) (línea \($0.line))\n\($0.text)" }
        if let f = (try? Paths.fm.contentsOfDirectory(at: Paths.crashes, includingPropertiesForKeys: nil))?.max(by: { $0.lastPathComponent < $1.lastPathComponent }), let t = try? String(contentsOf: f, encoding: .utf8) { o += ["", "== \(f.lastPathComponent)", String(t.prefix(20_000))] }
        o += ["", "== Consola"] + s.lines.filter { !$0.text.hasPrefix("\tat ") }.suffix(400).map { "\($0.num) \($0.text)" }
        return o.joined(separator: "\n")
    }
    static func file() -> URL {
        let u = Paths.tmp.appendingPathComponent("informe-cubehost.txt")
        try? text().write(to: u, atomically: true, encoding: .utf8)
        return u
    }
}

/// iOS guarda un informe cada vez que cierra un proceso: ahí dice si fue por memoria o por otra cosa.
enum Death {
    struct Cause { var title: String; var meaning: String; var solution: String; var memory = true }
    private static let less = "Cierra otras apps, usa el modo Fresco o baja la RAM en Ajustes → Energía y RAM. Reiniciar el iPhone también libera memoria."
    static let unknown = Cause(title: "iOS cerró el servidor de golpe", meaning: "No dejó informe, pero casi siempre es por falta de memoria.", solution: less)

    static func why(_ since: Date) async -> Cause {
        #if targetEnvironment(simulator)
        return unknown
        #else
        // El informe tarda unos segundos en aparecer
        for _ in 0..<5 {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            if let c = await Task.detached(operation: { read(since) }).value { return c }
        }
        return unknown
        #endif
    }

    static func read(_ since: Date) -> Cause? {
        let dirs = ["/var/mobile/Library/Logs/CrashReporter", "/var/mobile/Library/Logs/CrashReporter/Retired", "/var/mobile/Library/Logs/DiagnosticReports"].map { URL(fileURLWithPath: $0) }
        let files = dirs.flatMap { (try? FileManager.default.contentsOfDirectory(at: $0, includingPropertiesForKeys: [.contentModificationDateKey])) ?? [] }
            .filter { f in ["JetsamEvent", "cubejava", "CubeHost", "java"].contains { f.lastPathComponent.hasPrefix($0) } }
            .compactMap { f -> (URL, Date)? in (try? f.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate).map { (f, $0) } }
            .filter { $0.1 > since }.sorted { $0.1 > $1.1 }
        for (f, _) in files.prefix(6) { if let t = try? String(contentsOf: f, encoding: .utf8), let c = parse(t) { return c } }
        return nil
    }

    /// La primera línea es un resumen y lo demás es el informe, los dos en JSON.
    static func parse(_ t: String) -> Cause? {
        guard let i = t.firstIndex(of: "\n"), let j = try? JSONSerialization.jsonObject(with: Data(t[i...].utf8)) as? [String: Any] else { return nil }
        if let all = j["processes"] as? [[String: Any]] {
            let page = ((j["memoryStatus"] as? [String: Any])?["pageSize"] as? Int) ?? 16384
            guard let p = all.first(where: { ["cubejava", "CubeHost"].contains($0["name"] as? String ?? "") && $0["reason"] != nil }), let r = p["reason"] as? String else { return nil }
            let mb = ((p["rpages"] as? Int) ?? 0) * page / 1_048_576, used = mb > 0 ? " Tenía \(mb) MB en ese momento." : ""
            if r.contains("per-process") || r.contains("highwater") { return Cause(title: "Pasó el límite de memoria de iOS", meaning: "iOS le permite cierta memoria a cada programa y el servidor la pasó (\(r)).\(used)", solution: less) }
            if r.contains("vm-") || r.contains("pageshortage") || r.contains("thrashing") || r.contains("compressor") { return Cause(title: "El iPhone se quedó sin RAM", meaning: "Había muy poca memoria libre y iOS cerró el servidor (\(r)).\(used)", solution: less) }
            return Cause(title: "iOS cerró el servidor", meaning: "La razón que dejó escrita es \"\(r)\".\(used)", solution: less)
        }
        if let e = j["termination"] as? [String: Any], let ns = e["namespace"] as? String {
            let what = (e["indicator"] as? String) ?? (e["reasons"] as? [String])?.joined(separator: " ") ?? ""
            if ns == "CODESIGNING" { return Cause(title: "iOS no aceptó la firma de una pieza", meaning: "Cerró el servidor por la firma de una librería (\(what)).", solution: "Instala el IPA con TrollStore o AppSync Unified sin volver a firmarlo, y comparte el informe desde Consola → Problemas.", memory: false) }
            return Cause(title: "Java se cerró por un error", meaning: "iOS anotó: \(ns) \(what).", solution: "Comparte el informe desde Consola → Problemas para revisarlo.", memory: false)
        }
        return nil
    }
}

/// Si la app se cerró de golpe, guarda lo que anotó iOS para mandarlo en el informe.
enum AppCrash {
    private static let key = "ultimo-cierre", seen = "ultimo-cierre-visto"
    static var last: String { UserDefaults.standard.string(forKey: key) ?? "" }
    static func look() {
        #if !targetEnvironment(simulator)
        let since = Date(timeIntervalSince1970: UserDefaults.standard.double(forKey: seen))
        UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: seen)
        guard since.timeIntervalSince1970 > 0 else { return }
        Task.detached(priority: .utility) {
            let dir = URL(fileURLWithPath: "/var/mobile/Library/Logs/CrashReporter")
            let all = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
            func when(_ u: URL) -> Date { (try? u.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast }
            let mine = all.filter { ($0.lastPathComponent.hasPrefix("CubeHost") || $0.lastPathComponent.hasPrefix("JetsamEvent")) && when($0) > since }.sorted { when($0) > when($1) }
            for f in mine.prefix(5) {
                guard let t = try? String(contentsOf: f, encoding: .utf8) else { continue }
                if let d = detail(t) { UserDefaults.standard.set("\(f.lastPathComponent)\n\(d)", forKey: key); return }
                if let c = Death.parse(t) { UserDefaults.standard.set("\(f.lastPathComponent)\n\(c.title). \(c.meaning)", forKey: key); return }
            }
        }
        #endif
    }
    /// Lo útil de un informe de cierre: el tipo de error y en qué función pasó.
    static func detail(_ t: String) -> String? {
        guard let i = t.firstIndex(of: "\n"), let j = try? JSONSerialization.jsonObject(with: Data(t[i...].utf8)) as? [String: Any], let threads = j["threads"] as? [[String: Any]] else { return nil }
        let images = j["usedImages"] as? [[String: Any]] ?? [], k = j["faultingThread"] as? Int ?? 0
        func frames(_ a: [[String: Any]]) -> [String] {
            a.prefix(22).map { f in
                let n = f["imageIndex"] as? Int ?? -1, name = images.indices.contains(n) ? images[n]["name"] as? String ?? "?" : "?"
                return "  \(name) \(f["symbol"] as? String ?? "+\(f["imageOffset"] ?? "?")")"
            }
        }
        var o = ["\(j["exception"] ?? "")", "\(j["termination"] ?? "")", "\(j["asi"] ?? "")"]
        if let e = j["lastExceptionBacktrace"] as? [[String: Any]] { o += ["Excepción:"] + frames(e) }
        if threads.indices.contains(k) { o += ["Hilo \(k):"] + frames(threads[k]["frames"] as? [[String: Any]] ?? []) }
        return String(o.joined(separator: "\n").prefix(6000))
    }
}
