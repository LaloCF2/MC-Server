import SwiftUI

/// Revisa todo lo que hace falta para jugar y ofrece arreglarlo.
struct CheckView: View {
    @ObservedObject private var s = Server.shared
    @ObservedObject private var pl = Plugins.shared
    @ObservedObject private var u = Unlock.shared
    @ObservedObject private var d = Doctor.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var share: ShareItem?
    @State private var fixing = false
    private struct Item: Identifiable { let id: String; let ok: Bool; let text: String; var fix: String?; var act: (() -> Void)? }
    private var items: [Item] {
        let free = Paths.free, disk = free > 1_500_000_000
        return [
            Item(id: "Permiso para correr Java", ok: u.full, text: u.reason, fix: u.full ? nil : "Volver a revisar") { Task { await Unlock.shared.check() } },
            Item(id: "Paper", ok: Paths.exists(Paths.paper), text: pl.installed["paper"]?.label ?? "Falta descargarlo", fix: Paths.exists(Paths.paper) ? nil : "Descargar") { Task { await SetupModel.shared.download() } },
            Item(id: "Entrada de Bedrock", ok: Plugins.has("geyser") && Plugins.has("floodgate"), text: "Geyser y Floodgate", fix: Plugins.has("geyser") && Plugins.has("floodgate") ? nil : "Descargar") { Task { await SetupModel.shared.download() } },
            Item(id: "Librería de Bedrock", ok: Paths.exists(Paths.natives.appendingPathComponent("libdatachannel-java.dylib")), text: "WebRTC, necesaria desde Bedrock 26.60"),
            Item(id: "Mundo", ok: !d.issues.contains { $0.title == "El mundo quedó a medias" }, text: prefs.c.creating.contains(Paths.world.lastPathComponent) ? "Se termina de crear en el próximo encendido" : Paths.exists(Paths.world) ? "\(Paths.world.lastPathComponent) · \(bytes(Paths.size(Paths.world)))" : "Se crea al encender"),
            Item(id: "Espacio libre", ok: disk, text: "\(bytes(free)) libres" + (disk ? "" : ". Hacen falta al menos 1.5 GB")),
            Item(id: "Red Wi-Fi", ok: Phone.ip != nil, text: Phone.ip.map { "Tu dirección es \($0)" } ?? "Conéctate a una red para que puedan entrar"),
            Item(id: "Segundo plano", ok: prefs.c.background, text: prefs.c.background ? "Sigue encendido con la pantalla apagada" : "Al salir de la app iOS puede cerrar el servidor", fix: prefs.c.background ? nil : "Activar") { Prefs.shared.c.background = true },
            Item(id: "Lista blanca", ok: Properties()["white-list"] != "true", text: Properties()["white-list"] == "true" ? "Encendida: solo entran los permitidos" : "Apagada: entra cualquiera con la dirección", fix: Properties()["white-list"] == "true" ? "Apagar" : nil) { var p = Properties(); p["white-list"] = "false"; p.save(); if Server.shared.online { Server.shared.send("whitelist off") }; Hud.shared.show("Lista blanca apagada") },
            Item(id: "Temperatura", ok: ProcessInfo.processInfo.thermalState.rawValue < 2, text: Phone.temp.0),
        ]
    }
    var body: some View {
        let list = items, bad = list.filter { !$0.ok }.count
        return List {
            Section { VStack(spacing: 10) { Image(systemName: bad == 0 ? "checkmark.seal.fill" : "wrench.and.screwdriver.fill").font(.system(size: 48)).foregroundColor(bad == 0 ? .green : .orange); Text(bad == 0 ? "Todo listo" : bad == 1 ? "Hay 1 cosa por revisar" : "Hay \(bad) cosas por revisar").font(.title3.bold()) }.frame(maxWidth: .infinity).padding(.vertical, 10) }
            Section { ForEach(list) { i in HStack(spacing: 12) { Image(systemName: i.ok ? "checkmark.circle.fill" : "exclamationmark.circle.fill").foregroundColor(i.ok ? .green : .orange).font(.title3); VStack(alignment: .leading, spacing: 1) { Text(i.id); Text(i.text).font(.footnote).foregroundColor(.secondary) }; Spacer(); if let f = i.fix { Button(f) { i.act?() }.buttonStyle(.bordered).buttonBorderShape(.capsule).font(.footnote.bold()) } } } }
            Section { Button { share = ShareItem(items: [Report.file()]) } label: { Row(icon: "square.and.arrow.up.fill", color: .blue, title: "Compartir informe", sub: "Todo lo del servidor en un archivo, para pedir ayuda") }; NavigationLink { HelpView() } label: { Row(icon: "questionmark.circle.fill", color: .purple, title: "Ayuda") } }
        }
        .listStyle(.insetGrouped).navigationTitle("Diagnóstico").navigationBarTitleDisplayMode(.inline).sheet(item: $share) { Share(items: $0.items) }
    }
}

struct HelpView: View {
    private let faq: [(String, String, String)] = [
        ("person.2.fill", "¿Cómo entran mis amigos de Bedrock?", "En Minecraft: Jugar → Servidores → Agregar servidor. Pon la dirección y el puerto que salen en Servidor. Deben estar en tu misma red Wi-Fi."),
        ("globe", "¿Y desde otra casa?", "Herramientas → Jugar con amigos. Activa el modo en línea y comparte la dirección. Si no conecta, abre el puerto del módem o usa la VPN gratis."),
        ("moon.fill", "¿Puedo apagar la pantalla?", "Sí, con \"Seguir en segundo plano\" encendido en Ajustes. No cierres la app desde el selector de apps: eso puede cortar el servidor."),
        ("exclamationmark.triangle.fill", "No enciende", "Abre Consola → Problemas. Ahí sale qué falló y cómo se arregla. Si no queda claro, usa \"Compartir informe\"."),
        ("speedometer", "Va lento", "Baja la distancia en Ajustes → Ajuste fino, o usa el modo Fresco. Cierra otras apps y quítale la funda si se calienta."),
        ("tshirt.fill", "Las skins salen como Steve", "Herramientas → Skins → Arreglar skins. Después reinicia el servidor y que vuelvan a entrar."),
        ("arrow.triangle.2.circlepath", "Tengo un mundo de Bedrock", "En Minecraft exporta el mundo como .mcworld. Ábrelo en Herramientas → Convertidor, conviértelo a Java y toca \"Usar aquí\"."),
        ("lock.open.fill", "Sin jailbreak", "La app maneja un CubeHost que esté en otro teléfono o PC. Para encender el servidor aquí hace falta jailbreak o TrollStore."),
    ]
    var body: some View { List { ForEach(faq, id: \.1) { f in DisclosureGroup { Text(f.2).font(.subheadline).foregroundColor(.secondary).padding(.vertical, 4) } label: { Row(icon: f.0, color: .purple, title: f.1) } } }.listStyle(.insetGrouped).navigationTitle("Ayuda").navigationBarTitleDisplayMode(.inline) }
}
