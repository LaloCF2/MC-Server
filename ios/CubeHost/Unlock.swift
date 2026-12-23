import Foundation
import SwiftUI

/// Averigua si este iPhone puede correr el servidor aquí mismo. Eso solo es posible con jailbreak
/// (o TrollStore), porque iOS normal no deja abrir procesos ni que Java cree código.
@MainActor final class Unlock: ObservableObject {
    static let shared = Unlock()
    enum Kind: String { case checking, jailbreak, trollstore, simulator, none }
    @Published private(set) var kind: Kind = .checking
    /// Java pasó la prueba de verdad.
    @Published private(set) var full = false
    @Published private(set) var reason = ""

    var title: String {
        switch kind {
        case .checking: return "Revisando tu iPhone…"
        case .jailbreak: return "iPhone con jailbreak"
        case .trollstore: return "Instalado con TrollStore"
        case .simulator: return "Simulador"
        case .none: return "iPhone sin jailbreak"
        }
    }

    private static func detect() -> Kind {
        #if targetEnvironment(simulator)
        return ProcessInfo.processInfo.environment["CUBE_LOCKED"] == "1" ? .none : .simulator
        #else
        let fm = FileManager.default
        let marks = ["/var/jb/usr", "/var/jb/.installed_dopamine", "/var/jb/.installed_palera1n", "/cores/binpack", "/var/binpack", "/Applications/Sileo.app", "/Applications/Cydia.app",
                     "/Applications/Zebra.app", "/usr/lib/libhooker.dylib", "/usr/lib/substrate", "/usr/lib/TweakInject", "/usr/lib/pspawn_payload-stg2.dylib", "/var/lib/dpkg/status"]
        if marks.contains(where: { fm.fileExists(atPath: $0) }) { return .jailbreak }
        if fm.fileExists(atPath: Bundle.main.bundleURL.deletingLastPathComponent().appendingPathComponent("_TrollStore").path) { return .trollstore }
        return .none
        #endif
    }

    func check() async {
        kind = .checking
        let k = Self.detect()
        guard k != .none else { kind = .none; full = false; reason = "iOS no permite encender un servidor sin jailbreak. Aun así puedes controlar uno que esté en otro teléfono o PC."; return }
        let ok = await Task.detached { () -> Int32 in
            guard Paths.exists(Paths.helper) else { return -2 }
            var pid: pid_t = 0
            var args: [UnsafeMutablePointer<CChar>?] = [strdup(Paths.helper.path), strdup("--check"), nil]
            defer { args.forEach { free($0) } }
            let r = posix_spawn(&pid, Paths.helper.path, nil, nil, &args, environ)
            if r != 0 { return -r }
            var st: Int32 = 0
            waitpid(pid, &st, 0)
            return cube_exited(st)
        }.value
        kind = k
        full = ok == 0
        reason = full ? "Todo desbloqueado: el servidor corre aquí mismo."
            : "Hay \(k == .trollstore ? "TrollStore" : "jailbreak"), pero iOS no dejó abrir Java (código \(ok)). Instala el IPA con TrollStore, o con AppSync Unified desde Filza o Sileo, sin volver a firmarlo con Sideloadly o AltStore: esa firma quita los permisos."
    }
}
