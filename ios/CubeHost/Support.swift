import SwiftUI
import Combine
import UIKit

/// Carpetas de la app.
enum Paths {
    static let fm = FileManager.default
    static let root: URL = {
        let docs = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
        // Sin sandbox "Documents" es el de todo el iPhone: se usa una carpeta propia
        let own = docs.path.contains("/Containers/") || docs.path.contains("/CoreSimulator/")
        let u = own ? docs : docs.appendingPathComponent("CubeHost", isDirectory: true)
        try? fm.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }()
    static func dir(_ n: String) -> URL {
        let u = root.appendingPathComponent(n, isDirectory: true)
        try? fm.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    static var server: URL { dir("server") }
    static var plugins: URL { dir("server/plugins") }
    static var backups: URL { dir("respaldos") }
    static var tmp: URL { dir("tmp") }
    static var paper: URL { server.appendingPathComponent("paper.jar") }
    static var props: URL { server.appendingPathComponent("server.properties") }
    static var log: URL { root.appendingPathComponent("consola.log") }
    static var input: URL { root.appendingPathComponent("entrada") }
    static var pid: URL { root.appendingPathComponent("servidor.pid") }
    static var versions: URL { root.appendingPathComponent("versiones.json") }
    static var java: URL { Bundle.main.bundleURL.appendingPathComponent("java") }
    /// iOS puede quitarle el permiso de ejecutar a los programas extra; en ese caso la app se abre a sí misma.
    static var launcher: [String] {
        let h = Bundle.main.bundleURL.appendingPathComponent("cubejava").path
        return access(h, X_OK) == 0 ? [h] : [Bundle.main.executablePath ?? h, "--cubejava"]
    }
    static var natives: URL { Bundle.main.bundleURL.appendingPathComponent("natives") }
    static func exists(_ u: URL) -> Bool { fm.fileExists(atPath: u.path) }
    static func size(_ u: URL) -> Int64 {
        var isDir: ObjCBool = false
        guard fm.fileExists(atPath: u.path, isDirectory: &isDir) else { return 0 }
        if !isDir.boolValue { return Int64((try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
        var total: Int64 = 0
        if let e = fm.enumerator(at: u, includingPropertiesForKeys: [.fileSizeKey]) {
            for case let f as URL in e { total += Int64((try? f.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
        }
        return total
    }
}

struct Fail: LocalizedError {
    let text: String
    init(_ t: String) { text = t }
    var errorDescription: String? { text }
}

enum Power: String, Codable, CaseIterable, Identifiable {
    case auto, saver, balanced, max
    var id: String { rawValue }
    var name: String { ["auto": "Automático", "saver": "Fresco", "balanced": "Equilibrado", "max": "Máximo"][rawValue]! }
    var desc: String {
        switch self {
        case .auto: return "La app elige según tu iPhone"
        case .saver: return "Menos calor y batería. Menos mobs y se ve menos lejos"
        case .balanced: return "Buen rendimiento sin calentar de más"
        case .max: return "Todo lo que da el iPhone. Se calienta más"
        }
    }
    var icon: String { ["auto": "wand.and.stars", "saver": "snowflake", "balanced": "leaf.fill", "max": "bolt.fill"][rawValue]! }
    var real: Power { self == .auto ? (Phone.ramMB < 3500 ? .saver : .balanced) : self }
    var view: Int { [.saver: 4, .balanced: 6, .max: 10][real] ?? 6 }
    var sim: Int { [.saver: 3, .balanced: 4, .max: 6][real] ?? 4 }
    var monsters: Int { [.saver: 28, .balanced: 50, .max: 70][real] ?? 50 }
    var cpus: Int? { [.saver: 2, .balanced: 4][real] }
}

enum Phone {
    static let ramMB = Int(ProcessInfo.processInfo.physicalMemory / 1_048_576)
    static let cores = ProcessInfo.processInfo.activeProcessorCount
    static var autoHeap: Int {
        switch ramMB {
        case ..<2300: return 640
        case ..<3500: return 1024
        case ..<4600: return 1536
        case ..<6500: return 2048
        default: return 3072
        }
    }
    static var maxHeap: Int { Swift.max(768, Int(Double(ramMB) * 0.6) / 256 * 256) }
    static var name: String {
        if let s = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] { return s }
        var i = utsname(); uname(&i)
        return withUnsafeBytes(of: &i.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    }
    static var ip: String? {
        var out: [String: String] = [:]; var p: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&p) == 0 else { return nil }
        defer { freeifaddrs(p) }
        var c = p
        while let a = c {
            if let sa = a.pointee.ifa_addr, sa.pointee.sa_family == UInt8(AF_INET) {
                var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                getnameinfo(sa, socklen_t(sa.pointee.sa_len), &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST)
                out[String(cString: a.pointee.ifa_name)] = String(cString: host)
            }
            c = a.pointee.ifa_next
        }
        return out["en0"] ?? out["bridge100"] ?? out.first { $0.key.hasPrefix("en") || $0.key.hasPrefix("utun") }?.value
    }
    static var temp: (String, Color) {
        switch ProcessInfo.processInfo.thermalState {
        case .nominal: return ("Fresco", .green)
        case .fair: return ("Tibio", .yellow)
        case .serious: return ("Caliente", .orange)
        default: return ("Muy caliente", .red)
        }
    }
}

struct Remote: Codable, Equatable { var host = ""; var port = 25575; var password = "" }

/// Lo que elige el usuario. Se guarda solo.
struct Config: Codable {
    enum Mode: String, Codable { case local, remote }
    var mode: Mode = .local
    var ready = false
    var eula = false
    var heap = 0
    var power: Power = .auto
    var autoRestart = true
    var keepAwake = true
    var haptics = true
    var bedrockPort = 19132
    var remote = Remote()
    var backupHours = 0
    var backupKeep = 5
    var accent = 0
    var look = 0
    var customKits: [Kit] = []
    var knownPlayers: [String] = []
}

@MainActor final class Prefs: ObservableObject {
    static let shared = Prefs()
    @Published var c: Config { didSet { if let d = try? JSONEncoder().encode(c) { UserDefaults.standard.set(d, forKey: "config") } } }
    init() {
        c = UserDefaults.standard.data(forKey: "config").flatMap { try? JSONDecoder().decode(Config.self, from: $0) } ?? Config()
    }
    var heap: Int { c.heap == 0 ? min(Phone.autoHeap, Phone.maxHeap) : c.heap }
    static let accents: [(String, Color)] = [("Esmeralda", Color(red: 0.13, green: 0.77, blue: 0.47)), ("Azul", .blue), ("Morado", .purple), ("Rosa", .pink), ("Naranja", .orange), ("Celeste", .cyan)]
    var accent: Color { Self.accents[min(max(c.accent, 0), Self.accents.count - 1)].1 }
    var scheme: ColorScheme? { c.look == 1 ? .light : c.look == 2 ? .dark : nil }
}

/// Avisos cortos arriba de la pantalla.
@MainActor final class Hud: ObservableObject {
    static let shared = Hud()
    struct Note: Equatable { let id = UUID(); let icon: String; let text: String; let tint: Color }
    @Published var note: Note?
    private var task: Task<Void, Never>?
    func show(_ text: String, _ icon: String = "checkmark.circle.fill", _ tint: Color = .green) {
        withAnimation(.spring(response: 0.4, dampingFraction: 0.8)) { note = Note(icon: icon, text: text, tint: tint) }
        task?.cancel()
        task = Task { try? await Task.sleep(nanoseconds: 2_600_000_000); if !Task.isCancelled { withAnimation(.spring()) { note = nil } } }
    }
    func bad(_ text: String) { show(text, "exclamationmark.triangle.fill", .orange); Haptic.warn() }
}

@MainActor enum Haptic {
    static func tap() { if Prefs.shared.c.haptics { UIImpactFeedbackGenerator(style: .light).impactOccurred() } }
    static func big() { if Prefs.shared.c.haptics { UIImpactFeedbackGenerator(style: .heavy).impactOccurred() } }
    static func ok() { if Prefs.shared.c.haptics { UINotificationFeedbackGenerator().notificationOccurred(.success) } }
    static func warn() { if Prefs.shared.c.haptics { UINotificationFeedbackGenerator().notificationOccurred(.warning) } }
}

extension String {
    func match(_ p: String) -> [String]? {
        guard let rx = Rx.get(p), let m = rx.firstMatch(in: self, range: NSRange(startIndex..., in: self)) else { return nil }
        return (0..<m.numberOfRanges).map { i in Range(m.range(at: i), in: self).map { String(self[$0]) } ?? "" }
    }
    func has(_ p: String) -> Bool { match(p) != nil }
    func replacing(rx p: String, with t: String) -> String {
        guard let rx = Rx.get(p) else { return self }
        return rx.stringByReplacingMatches(in: self, range: NSRange(startIndex..., in: self), withTemplate: t)
    }
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}

/// Expresiones regulares guardadas (crearlas cada vez gasta mucha batería).
enum Rx {
    private static var cache: [String: NSRegularExpression] = [:]
    private static let lock = NSLock()
    static func get(_ p: String) -> NSRegularExpression? {
        lock.lock(); defer { lock.unlock() }
        if let r = cache[p] { return r }
        let r = try? NSRegularExpression(pattern: p, options: [.caseInsensitive])
        cache[p] = r
        return r
    }
}

func bytes(_ n: Int64) -> String { ByteCountFormatter.string(fromByteCount: n, countStyle: .file) }
func compareVersions(_ a: String, _ b: String) -> Int {
    let x = a.split(separator: ".").map { Int($0.prefix { $0.isNumber }) ?? 0 }, y = b.split(separator: ".").map { Int($0.prefix { $0.isNumber }) ?? 0 }
    for i in 0..<max(x.count, y.count) { let p = i < x.count ? x[i] : 0, q = i < y.count ? y[i] : 0; if p != q { return p < q ? -1 : 1 } }
    return 0
}
