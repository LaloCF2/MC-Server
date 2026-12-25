import SwiftUI

/// El mismo ejecutable sirve para la app y para el proceso aparte donde corre Java.
@main enum Main {
    static func main() {
        if CommandLine.arguments.dropFirst().first == "--cubejava" { exit(cube_main(CommandLine.argc, CommandLine.unsafeArgv, 1)) }
        CubeHostApp.main()
    }
}

struct CubeHostApp: App {
    @StateObject private var prefs = Prefs.shared
    @Environment(\.scenePhase) private var phase
    var body: some Scene {
        WindowGroup {
            Root().environmentObject(prefs).tint(prefs.accent).accentColor(prefs.accent).preferredColorScheme(prefs.scheme)
                .onOpenURL { FarLink.shared.offer($0.absoluteString) }
                .onChange(of: phase) { p in if p == .active { FarLink.shared.wake(); if Unlock.shared.full { cube_keep_app() }; Task { FarHost.shared.sync() } } }
                .task { AppCrash.look(); await Unlock.shared.check(); if Unlock.shared.full { cube_keep_app() }; Server.shared.reattach(); FarHost.shared.sync(); Planner.shared.start(); if let l = ProcessInfo.processInfo.environment["CUBE_ENLACE"] { FarLink.shared.offer(l) } else if Server.shared.far { FarLink.shared.start() }; if prefs.c.autoStart, prefs.c.ready, !Server.shared.active, !Server.shared.remote, Server.shared.problem() == nil { Server.shared.start() } }
        }
    }
}

/// Qué pestaña está abierta, para poder saltar entre pantallas.
@MainActor final class Router: ObservableObject {
    static let shared = Router()
    @Published var tab = 0
    @Published var problems = false
}

struct Root: View {
    @EnvironmentObject private var prefs: Prefs
    @ObservedObject private var server = Server.shared
    @ObservedObject private var hud = Hud.shared
    @ObservedObject private var doctor = Doctor.shared
    @ObservedObject private var router = Router.shared
    @ObservedObject private var far = FarLink.shared
    var body: some View {
        ZStack(alignment: .top) {
            if prefs.c.ready { tabs } else { SetupView() }
            if let n = hud.note {
                HStack(spacing: 9) { Image(systemName: n.icon).foregroundColor(n.tint); Text(n.text).font(.subheadline.weight(.semibold)).lineLimit(2) }
                    .padding(.horizontal, 18).padding(.vertical, 12).glass(30).shadow(color: .black.opacity(0.15), radius: 14, y: 5).padding(.horizontal, 20)
                    .transition(.move(edge: .top).combined(with: .opacity).combined(with: .scale(scale: 0.8))).id(n.id).zIndex(5).onTapGesture { withAnimation { hud.note = nil } }
            }
        }
        .background(Color.clear.alert("Controlar \"\(far.inbox?.name ?? "")\"", isPresented: Binding(get: { far.inbox != nil }, set: { if !$0 { far.inbox = nil } }), presenting: far.inbox) { c in
            Button("Conectar") { far.inbox = nil; far.add(c) }; Button("Cancelar", role: .cancel) {}
        } message: { c in Text(c.full ? "Podrás encenderlo, apagarlo y mandar comandos desde aquí, estés donde estés." : "Podrás ver su estado y su consola, sin cambiar nada.") })
        .alert("CubeHost", isPresented: Binding(get: { server.error != nil }, set: { if !$0 { server.error = nil } })) {
            Button("Entendido", role: .cancel) {}
            if !server.remote && doctor.bad > 0 { Button("Ver la causa") { router.tab = 1; router.problems = true } }
        } message: { Text(server.error ?? "") }
        .transaction { t in if prefs.c.calm { t.animation = nil } }
        .onChange(of: prefs.c.mode) { _ in DispatchQueue.main.async { FarHost.shared.sync() } }
        .onChange(of: server.active) { a in UIApplication.shared.isIdleTimerDisabled = a && !server.remote && prefs.c.keepAwake }
    }
    private var tabs: some View {
        TabView(selection: $router.tab) {
            HomeView().tabItem { Label("Servidor", systemImage: "cube.fill") }.tag(0)
            ConsoleView().tabItem { Label("Consola", systemImage: "terminal.fill") }.tag(1).badge(doctor.bad)
            PlayersView().tabItem { Label("Jugadores", systemImage: "person.2.fill") }.tag(2).badge(server.players.count)
            ToolsView().tabItem { Label("Herramientas", systemImage: "wand.and.stars") }.tag(3)
            SettingsView().tabItem { Label("Ajustes", systemImage: "gearshape.fill") }.tag(4)
        }
    }
}
