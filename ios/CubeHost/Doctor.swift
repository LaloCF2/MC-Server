import SwiftUI

enum Level: Int, Codable { case info, warn, error, cmd, system, bedrock
    var color: Color { switch self { case .info: return .primary; case .warn: return .orange; case .error: return .red; case .cmd: return .accentColor; case .system: return .teal; case .bedrock: return .purple } }
}
struct LogLine: Identifiable, Hashable { let id: Int; let num: Int; let text: String; let level: Level }

struct Issue: Identifiable, Hashable {
    enum Grade: Int { case fatal, error, warn, note
        var name: String { ["Grave", "Error", "Advertencia", "Normal"][rawValue] }
        var color: Color { [.red, .red, .orange, .gray][rawValue] }
        var icon: String { ["xmark.octagon.fill", "exclamationmark.circle.fill", "exclamationmark.triangle.fill", "info.circle.fill"][rawValue] }
    }
    let id: String; var grade: Grade; var title: String; var meaning: String; var solution: String; let source: String
    let line: Int; var lastLine: Int; var lineId: Int; var text: String; var count = 1; var detail: [String] = []; var fix: String
}

/// Lee la consola y explica en español qué falló, en qué línea y cómo se arregla.
@MainActor final class Doctor: ObservableObject {
    static let shared = Doctor()
    @Published private(set) var issues: [Issue] = []
    private var last: String?
    private var trace = 0
    private static let traceRx = "^\\s+at |^\\s*\\.\\.\\. \\d+ more|^\\s*Caused by: |^\\s*Suppressed: |^[a-zA-Z_][\\w$]*(\\.[a-zA-Z_][\\w$]*)+(Exception|Error|Throwable)\\b"
    private static let head = "^\\[[^\\]]*]:?\\s*"
    private static let dump = "^-{3,}|^Current Thread:|^PID: |^(?:Stack|Monitors?|Thread is waiting|Locked on)\\b|Server thread dump \\(|^Entire Thread Dump|^\\[ChunkTaskScheduler] Chunk (?:wait|holder)\\b|DO NOT REPORT THIS TO PAPER|\\((?:[\\w$]+\\.java:\\d+|Native Method|Unknown Source)\\)\\s*$"
    var bad: Int { issues.filter { $0.grade == .fatal || $0.grade == .error }.count }
    var worth: [Issue] { issues.filter { $0.grade != .note }.sorted { $0.grade.rawValue < $1.grade.rawValue } }
    var notes: [Issue] { issues.filter { $0.grade == .note } }

    static func isTrace(_ s: String) -> Bool { s.has(traceRx) }
    func clear() { issues = []; last = nil; trace = 0 }

    private static func help(_ n: String) -> String {
        switch n {
        case "NullPointerException": return "Un plugin esperaba un dato que no estaba."
        case "NoSuchMethodError", "NoClassDefFoundError", "ClassNotFoundException", "NoSuchFieldError", "AbstractMethodError": return "El plugin no es compatible con esta versión de Minecraft."
        case "FileNotFoundException", "NoSuchFileException": return "No encontró un archivo que necesitaba."
        case "AccessDeniedException": return "iOS no lo dejó usar un archivo."
        case "SQLException", "SQLiteException": return "Falló su base de datos."
        default: return "Es un error interno del servidor o de un plugin."
        }
    }

    func feed(_ l: LogLine) {
        let clean = l.text.replacing(rx: Self.head, with: "")
        if l.level == .error, l.text.hasPrefix("["), clean.has(Self.dump) { return }
        if let k = last, Self.isTrace(l.text) {
            if trace > 0, let i = issues.firstIndex(where: { $0.id == k }) {
                trace -= 1
                if issues[i].grade != .note {
                    issues[i].detail.append(l.text.trimmed)
                    if issues[i].detail.count == 1 || l.text.contains("Caused by") { improve(i, l.text) }
                }
            }
            return
        }
        guard l.level == .warn || l.level == .error else {
            if l.level != .cmd, l.level != .system, let r = GameData.shared.doctor.first(where: { $0.level == "FATAL" && l.text.has($0.rx) }) { add(l, clean, r) } else { last = nil }
            return
        }
        if let r = GameData.shared.doctor.first(where: { l.text.has($0.rx) }) { add(l, clean, r) } else { generic(l, clean) }
    }

    /// La causa real viene en la segunda línea o en "Caused by": con ella se explica mucho mejor.
    private func improve(_ i: Int, _ t: String) {
        guard let m = t.match("([A-Za-z_][\\w$]*(?:Exception|Error))\\b") else { return }
        if issues[i].text.count < 700 { issues[i].text += "\n" + t.trimmed.prefix(300) }
        if let r = GameData.shared.doctor.first(where: { ["FATAL", "ERROR"].contains($0.level) && t.has($0.rx) }) {
            let g = t.match(r.rx) ?? []
            if r.title.contains("{") || issues[i].title.contains("falló al encender") { issues[i].meaning = (issues[i].meaning.components(separatedBy: " Causa:").first ?? "") + " Causa: " + fill(r.meaning, g) }
            else { issues[i].grade = r.level == "FATAL" ? .fatal : .error; issues[i].title = r.title; issues[i].meaning = fill(r.meaning, g); issues[i].solution = r.solution; issues[i].fix = r.fix }
            return
        }
        issues[i].meaning = (issues[i].meaning.components(separatedBy: " Causa:").first ?? "") + " Causa: " + Self.help(m[1])
    }

    /// Un problema que encontró la app, no la consola.
    func report(_ title: String, _ meaning: String, _ solution: String, fix: String, line: Int, id: Int) {
        put(Issue(id: "app" + title, grade: .fatal, title: title, meaning: meaning, solution: solution, source: "iOS", line: line, lastLine: line, lineId: id, text: title, fix: fix)); last = nil
    }

    private func source(_ s: String) -> String {
        guard let m = s.match("^\\[[^\\]]+]:?\\s*\\[([A-Za-z][\\w .$\\-]{1,90})]"), !m[1].contains(".") else { return "Servidor" }
        return m[1]
    }
    private func fill(_ s: String, _ m: [String]) -> String {
        var t = s
        for i in 1...3 { t = t.replacingOccurrences(of: "{\(i)}", with: i < m.count ? m[i] : "") }
        return t
    }
    private func add(_ l: LogLine, _ clean: String, _ r: DoctorRule) {
        let m = l.text.match(r.rx) ?? []
        let g: Issue.Grade = ["FATAL": .fatal, "ERROR": .error, "WARN": .warn][r.level] ?? .note
        let t = fill(r.title, m), src = source(l.text)
        put(Issue(id: t + (g == .note ? "" : src), grade: g, title: t, meaning: fill(r.meaning, m), solution: r.solution, source: src, line: l.num, lastLine: l.num, lineId: l.id, text: clean, fix: r.fix))
    }
    private func generic(_ l: LogLine, _ clean: String) {
        let src = source(l.text), body = clean.replacing(rx: "^\\[[^\\]]+]\\s*", with: ""), err = l.level == .error
        let key = src + body.replacing(rx: "[\\d.]+|0x\\w+|\"[^\"]*\"", with: "#").prefix(70)
        put(Issue(id: String(key), grade: err ? .error : .warn, title: src == "Servidor" ? (err ? "Error del servidor" : "Advertencia") : (err ? "\(src) reportó un error" : "\(src) avisa algo"),
                  meaning: "Dice: " + body.prefix(180), solution: src == "Servidor" ? "Si todo funciona bien, puedes ignorarlo. Si no, abre la línea en la consola y comparte esa parte." : "Si \(src) funciona bien, ignóralo. Si no, actualízalo en Plugins.",
                  source: src, line: l.num, lastLine: l.num, lineId: l.id, text: body, fix: src == "Servidor" ? "NONE" : "PLUGINS"))
    }
    private func put(_ i: Issue) {
        last = i.id
        if let k = issues.firstIndex(where: { $0.id == i.id }) { issues[k].count += 1; issues[k].lastLine = i.line; issues[k].lineId = i.lineId; trace = 0 }
        else { issues.append(i); trace = 30; if issues.count > 80 { issues.removeFirst() } }
    }
}
