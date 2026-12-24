import AVFoundation
import CoreImage.CIFilterBuiltins
import SwiftUI

/// Control a distancia: dejar este iPhone en casa o manejar otro aparato.
struct FarView: View {
    @EnvironmentObject private var prefs: Prefs
    @ObservedObject private var u = Unlock.shared
    @ObservedObject private var host = FarHost.shared
    @ObservedObject private var link = FarLink.shared
    @ObservedObject private var s = Server.shared
    @State private var side = 0
    @State private var adding = false
    @State private var code: FarCode?
    @State private var relay = false
    @State private var url = ""
    var body: some View {
        List {
            Section { Hero(side: side) }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            if u.full { Section { Picker("", selection: $side) { Text("Dejarlo en casa").tag(0); Text("Controlar otro").tag(1) }.pickerStyle(.segmented) }.listRowBackground(Color.clear).listRowInsets(EdgeInsets()) }
            if side == 0 && u.full { home } else { away }
        }
        .listStyle(.insetGrouped).navigationTitle("Control a distancia").navigationBarTitleDisplayMode(.inline)
        .onAppear { side = !u.full || s.far || (prefs.c.pairs.isEmpty && !prefs.c.fars.isEmpty) ? 1 : 0; url = prefs.c.broker }
        .sheet(isPresented: $adding) { NewPair { code = $0 } }
        .sheet(item: $code) { CodeSheet(code: $0) }
        .alert("Mi propio relevo", isPresented: $relay) {
            TextField("mqtts://usuario:clave@servidor:8883", text: $url).textInputAutocapitalization(.never).disableAutocorrection(true)
            Button("Guardar") { prefs.c.broker = url.trimmed; host.sync() }; Button("Cancelar", role: .cancel) {}
        } message: { Text("Vacío: usa los públicos. Si lo cambias, vuelve a leer el QR en los otros aparatos.") }
    }

    @ViewBuilder private var home: some View {
        if s.remote {
            Section { Empty(icon: "arrow.uturn.left.circle", title: "Este iPhone controla a otro", text: "Para dejar aquí el servidor, primero sal del otro en \"Controlar otro\".") }
        } else {
            if !prefs.c.pairs.isEmpty {
                Section {
                    Toggle(isOn: Binding(get: { prefs.c.share }, set: { prefs.c.share = $0; host.sync() })) { Row(icon: "antenna.radiowaves.left.and.right", color: host.relays > 0 ? .green : .gray, title: "Permitir el control", sub: !prefs.c.share ? "En pausa" : host.relays > 0 ? "Listo, desde cualquier internet" : "Conectando…") }.accessibilityIdentifier("permitir")
                }
            }
            Section {
                ForEach(prefs.c.pairs) { p in
                    Button { code = host.code(p) } label: { person(p, host.active.contains(p.id)) }
                }
                .onDelete { i in prefs.c.pairs.remove(atOffsets: i); host.sync() }
                Button { adding = true } label: { Label("Agregar aparato", systemImage: "plus.circle.fill").font(.body.weight(.semibold)) }
            } header: { Text("Quién lo puede controlar") } footer: { Text("Desliza a la izquierda para quitar uno: su código deja de servir de inmediato.") }
            Section {
                Button { relay = true } label: { Row(icon: "point.3.connected.trianglepath.dotted", color: .indigo, title: "Mi propio relevo", sub: prefs.c.broker.isEmpty ? "Ahora usa dos públicos y gratuitos" : prefs.c.broker) }
                NavigationLink { AllowRemoteView() } label: { Row(icon: "wifi", color: .cyan, title: "Control en la misma red", sub: "Con dirección y contraseña, sin internet") }
            } header: { Text("Más opciones") } footer: { Text("Deja el iPhone con internet y cargando, con CubeHost abierto o en segundo plano (no la cierres deslizando).\n\nLos dos aparatos se encuentran por un relevo público de internet, pero todo va cifrado: sin el código nadie puede leerlo ni mandar órdenes.") }
        }
    }

    private func person(_ p: Pair, _ live: Bool) -> some View {
        let when = live ? "conectado ahora" : p.seen == 0 ? "toca para ver su QR" : Ago.text(p.seen)
        return HStack { Row(icon: live ? "iphone.radiowaves.left.and.right" : "iphone", color: live ? .green : .blue, title: p.name, sub: (p.full ? "Puede controlar" : "Solo puede ver") + " · " + when); Image(systemName: "qrcode").foregroundColor(.secondary) }
    }

    @ViewBuilder private var away: some View {
        if !prefs.c.fars.isEmpty {
            Section {
                ForEach(prefs.c.fars) { f in
                    let using = f.id == prefs.c.far && s.remote
                    Button { Haptic.tap(); link.use(using ? "" : f.id) } label: {
                        HStack { Row(icon: "server.rack", color: using ? link.status.color : .blue, title: f.name, sub: using ? link.status.name : f.full ? "Toca para controlarlo" : "Toca para verlo"); if using { Text("Salir").font(.subheadline.bold()).foregroundColor(.orange) } else { Image(systemName: "chevron.right").font(.footnote.bold()).foregroundColor(.secondary) } }
                    }
                }
                .onDelete { i in i.map { prefs.c.fars[$0].id }.forEach(link.forget) }
            } header: { Text("Tus servidores") }
        }
        Section { AddFar() } footer: { Text("En el aparato que tiene el servidor toca \"Agregar aparato\" y lee aquí su QR. Puede ser un Android u otro iPhone.") }
        Section { NavigationLink { RemoteView() } label: { Row(icon: "wifi", color: .cyan, title: "En la misma red", sub: "Con dirección y contraseña, también sirve para una PC") } }
    }
}

/// Dibujo de los dos aparatos con la señal en medio.
private struct Hero: View {
    let side: Int
    @EnvironmentObject private var prefs: Prefs
    @ObservedObject private var host = FarHost.shared
    @ObservedObject private var link = FarLink.shared
    @State private var go = false
    private var tint: Color {
        if side == 0 { return !host.active.isEmpty ? .green : host.relays > 0 ? .blue : .gray }
        return link.status == .off ? .blue : link.status.color
    }
    private var says: String {
        if side == 0 { return host.active.isEmpty ? "Deja el servidor en casa y llévate el control" : "Alguien lo está controlando" }
        return link.status == .on ? "Controlando \(link.info.name)" : "Maneja tu servidor desde donde estés"
    }
    var body: some View {
        VStack(spacing: 14) {
            HStack(spacing: 16) {
                Badge("house.fill", tint, size: 64)
                ZStack {
                    Capsule().fill(tint.opacity(0.2)).frame(height: 5)
                    GeometryReader { g in ForEach(0..<3, id: \.self) { i in Circle().fill(tint).frame(width: 9, height: 9).position(x: go ? g.size.width - 5 : 5, y: g.size.height / 2).opacity(go ? 0.15 : 1).animation(prefs.c.calm ? nil : .easeInOut(duration: 1.8).repeatForever(autoreverses: true).delay(Double(i) * 0.4), value: go) } }
                    Image(systemName: "lock.fill").font(.footnote.bold()).foregroundColor(.white).frame(width: 30, height: 30).background(tint, in: Circle())
                }
                .frame(height: 32)
                Badge("iphone", tint, size: 64)
            }
            .padding(.horizontal, 26)
            Text(says).font(.headline).multilineTextAlignment(.center)
        }
        .padding(.vertical, 22).frame(maxWidth: .infinity).glass(28, tint: tint).onAppear { go = true }
    }
}

enum Ago { static func text(_ t: Double) -> String { let f = RelativeDateTimeFormatter(); f.locale = Locale(identifier: "es_MX"); return f.localizedString(for: Date(timeIntervalSince1970: t), relativeTo: Date()) } }

private struct NewPair: View {
    let done: (FarCode) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var full = true
    var body: some View {
        Nav {
            Form {
                Section { TextField("Nombre, por ejemplo Mi Samsung", text: $name) }
                Section { Toggle("Puede controlar", isOn: $full) } footer: { Text(full ? "Encender, apagar, comandos y respaldos." : "Solo verá el estado y la consola.") }
            }
            .navigationTitle("Agregar aparato").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Crear código") { let n = name.trimmed; let c = FarHost.shared.pair(n.isEmpty ? "Aparato \(Prefs.shared.c.pairs.count + 1)" : n, full: full); dismiss(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { done(c) } } }
            }
        }
        .half()
    }
}

struct CodeSheet: View {
    let code: FarCode
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var host = FarHost.shared
    @ObservedObject private var prefs = Prefs.shared
    @State private var share: ShareItem?
    private var pair: Pair? { prefs.c.pairs.first { $0.key == code.secret.b64 } }
    private var here: Bool { pair.map { host.active.contains($0.id) } ?? false }
    static func qr(_ s: String) -> UIImage? {
        let f = CIFilter.qrCodeGenerator(); f.message = Data(s.utf8); f.correctionLevel = "M"
        guard let o = f.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)), let c = CIContext().createCGImage(o, from: o.extent) else { return nil }
        return UIImage(cgImage: c)
    }
    var body: some View {
        Nav {
            ScrollView {
                VStack(spacing: 20) {
                    if let i = Self.qr(code.text) { Image(uiImage: i).interpolation(.none).resizable().scaledToFit().frame(maxWidth: 270).padding(18).background(.white, in: RoundedRectangle(cornerRadius: 28, style: .continuous)).accessibilityLabel("QR del control a distancia") }
                    if here { Label("Conectado", systemImage: "checkmark.circle.fill").font(.headline).foregroundColor(.green) }
                    else { Text("En el otro aparato abre CubeHost → Control a distancia → Controlar otro, y lee este QR o pega el código.").font(.subheadline).foregroundColor(.secondary).multilineTextAlignment(.center) }
                    HStack(spacing: 12) {
                        Button { UIPasteboard.general.string = code.text; Haptic.ok(); Hud.shared.show("Código copiado", "doc.on.doc.fill", .blue) } label: { Label("Copiar código", systemImage: "doc.on.doc").frame(maxWidth: .infinity) }
                        Button { share = ShareItem(items: [code.text]) } label: { Label("Enviar", systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                    }
                    .buttonStyle(.bordered).controlSize(.large)
                    Text("Quien tenga este código puede \(code.full ? "controlar" : "ver") tu servidor. No lo publiques.").font(.footnote).foregroundColor(.orange).multilineTextAlignment(.center)
                }
                .padding(24)
            }
            .navigationTitle(pair?.name ?? "Código").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } } }
            .sheet(item: $share) { Share(items: $0.items) }
        }
    }
}

/// Leer el QR o pegar el código.
struct AddFar: View {
    @State private var scan = false
    @State private var typing = false
    @State private var text = ""
    var body: some View {
        Group {
            Button { scan = true } label: { Label("Leer QR con la cámara", systemImage: "qrcode.viewfinder").font(.body.weight(.semibold)) }
            Button { if !(UIPasteboard.general.hasStrings && FarLink.shared.offer(UIPasteboard.general.string ?? "")) { typing = true } } label: { Label("Pegar código", systemImage: "doc.on.clipboard") }
        }
        .fullScreenCover(isPresented: $scan) { Scanner { t in scan = false; DispatchQueue.main.asyncAfter(deadline: .now() + 0.7) { if !FarLink.shared.offer(t) { Hud.shared.bad("Ese QR no es de CubeHost") } } } cancel: { scan = false } }
        .alert("Pegar código", isPresented: $typing) { TextField("cubehost://control…", text: $text).textInputAutocapitalization(.never).disableAutocorrection(true); Button("Agregar") { if !FarLink.shared.offer(text) { Hud.shared.bad("Ese código no es válido") }; text = "" }; Button("Cancelar", role: .cancel) {} }
    }
}

struct Scanner: View {
    let found: (String) -> Void; let cancel: () -> Void
    @State private var allowed: Bool?
    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if allowed == true { Camera(found: found).ignoresSafeArea(); RoundedRectangle(cornerRadius: 36, style: .continuous).strokeBorder(.white.opacity(0.9), lineWidth: 4).frame(width: 260, height: 260) }
            VStack {
                HStack { Spacer(); Button(action: cancel) { Image(systemName: "xmark").font(.headline).foregroundColor(.white).frame(width: 44, height: 44).background(.black.opacity(0.5), in: Circle()) }.accessibilityLabel("Cerrar") }
                Spacer()
                Text(allowed == false ? "Falta permiso de cámara. Actívalo en Ajustes del iPhone → CubeHost, o pega el código." : "Apunta al QR que muestra el otro aparato").font(.headline).foregroundColor(.white).multilineTextAlignment(.center).padding(18).background(.black.opacity(0.5), in: RoundedRectangle(cornerRadius: 20))
            }
            .padding(22)
        }
        .task { allowed = await AVCaptureDevice.requestAccess(for: .video) }
    }
    private struct Camera: UIViewControllerRepresentable {
        let found: (String) -> Void
        func makeUIViewController(context: Context) -> VC { let v = VC(); v.found = found; return v }
        func updateUIViewController(_ v: VC, context: Context) {}
        final class VC: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
            var found: ((String) -> Void)?
            private let session = AVCaptureSession()
            private var layer: AVCaptureVideoPreviewLayer?
            override func viewDidLoad() {
                super.viewDidLoad()
                guard let d = AVCaptureDevice.default(for: .video), let i = try? AVCaptureDeviceInput(device: d), session.canAddInput(i) else { return }
                session.addInput(i)
                let o = AVCaptureMetadataOutput(); guard session.canAddOutput(o) else { return }
                session.addOutput(o); o.setMetadataObjectsDelegate(self, queue: .main); o.metadataObjectTypes = [.qr]
                let l = AVCaptureVideoPreviewLayer(session: session); l.videoGravity = .resizeAspectFill; view.layer.addSublayer(l); layer = l
                let s = session; DispatchQueue.global().async { s.startRunning() }
            }
            override func viewDidLayoutSubviews() { super.viewDidLayoutSubviews(); layer?.frame = view.bounds }
            override func viewWillDisappear(_ a: Bool) { super.viewWillDisappear(a); let s = session; DispatchQueue.global().async { s.stopRunning() } }
            func metadataOutput(_ o: AVCaptureMetadataOutput, didOutput m: [AVMetadataObject], from c: AVCaptureConnection) {
                guard let t = (m.first as? AVMetadataMachineReadableCodeObject)?.stringValue, let f = found else { return }
                found = nil; AudioServicesPlaySystemSound(kSystemSoundID_Vibrate); f(t)
            }
        }
    }
}

// MARK: Chat

struct ChatLine: Identifiable { let id: Int; let who: String?; let text: String; let time: String
    static func from(_ l: LogLine) -> ChatLine? {
        if let m = l.text.match("^\\[(\\d\\d:\\d\\d):\\d\\d [A-Z]+]: (?:\\[Not Secure] )?<([^>]+)> (.*)$") { return ChatLine(id: l.id, who: m[2], text: m[3], time: m[1]) }
        if let m = l.text.match("^\\[(\\d\\d:\\d\\d):\\d\\d [A-Z]+]: (?:\\[Not Secure] )?\\[(?:Server|Rcon)] (.*)$") { return ChatLine(id: l.id, who: "", text: m[2], time: m[1]) }
        if let m = l.text.match("^\\[(\\d\\d:\\d\\d):\\d\\d [A-Z]+]: (\\S+) (joined the game|left the game|has made the advancement|has completed the challenge|has reached the goal)(.*)$") {
            return ChatLine(id: l.id, who: nil, text: m[3].hasPrefix("joined") ? "\(m[2]) entró" : m[3].hasPrefix("left") ? "\(m[2]) salió" : "\(m[2]) consiguió\(m[4].replacingOccurrences(of: "[", with: "").replacingOccurrences(of: "]", with: ""))", time: m[1])
        }
        return nil
    }
}

struct ChatView: View {
    @ObservedObject private var s = Server.shared
    @State private var chat: [ChatLine] = []
    @State private var text = ""
    var body: some View {
        VStack(spacing: 0) {
            if chat.isEmpty { Spacer(); Empty(icon: "bubble.left.and.bubble.right", title: "Nadie ha escrito", text: "Aquí salen los mensajes, quién entra y los logros."); Spacer() }
            else {
                ScrollViewReader { p in
                    ScrollView { LazyVStack(spacing: 8) { ForEach(chat) { c in bubble(c).id(c.id) } }.padding(14) }
                        .onAppear { p.scrollTo(chat.last?.id, anchor: .bottom) }.onChange(of: chat.last?.id) { i in withAnimation { p.scrollTo(i, anchor: .bottom) } }
                }
            }
            HStack(spacing: 10) {
                TextField("Escribe a todos", text: $text).padding(.horizontal, 16).padding(.vertical, 11).background(Color(.secondarySystemGroupedBackground), in: Capsule()).submitLabel(.send).onSubmit(send)
                Button(action: send) { Image(systemName: "arrow.up.circle.fill").font(.system(size: 34)) }.disabled(text.trimmed.isEmpty).accessibilityLabel("Enviar")
            }
            .padding(12)
        }
        .background(Color(.systemGroupedBackground).ignoresSafeArea()).navigationTitle("Chat").navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: read).onChange(of: s.lines.last?.id) { _ in read() }
    }
    private func read() { chat = s.lines.compactMap(ChatLine.from) }
    private func send() { let t = text.trimmed; guard !t.isEmpty, s.run("say \(t)") else { return }; text = "" }
    @ViewBuilder private func bubble(_ c: ChatLine) -> some View {
        if let w = c.who {
            let mine = w.isEmpty
            HStack(alignment: .bottom, spacing: 8) {
                if mine { Spacer(minLength: 50) } else { Avatar(name: w, size: 30) }
                VStack(alignment: .leading, spacing: 2) {
                    if !mine { Text(w).font(.caption.bold()).foregroundColor(.accentColor) }
                    Text(c.text).foregroundColor(mine ? .white : .primary); Text(c.time).font(.caption2).foregroundColor(mine ? .white.opacity(0.75) : .secondary)
                }
                .padding(.horizontal, 14).padding(.vertical, 9).background(mine ? Color.accentColor : Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                if !mine { Spacer(minLength: 50) }
            }
        } else { Text("\(c.text) · \(c.time)").font(.caption).foregroundColor(.secondary).frame(maxWidth: .infinity) }
    }
}

// MARK: Visitas

/// Una visita al servidor, en segundos desde 1970. out = 0 mientras sigue jugando.
struct Visit: Codable, Hashable { var name: String; var start: Double; var out: Double }

@MainActor final class Visits: ObservableObject {
    static let shared = Visits()
    @Published private(set) var all: [Visit]
    private let file = Paths.root.appendingPathComponent("visitas.json")
    init() { all = ((try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode([Visit].self, from: $0) } ?? []).filter { $0.out > 0 } }
    private func save() { if all.count > 400 { all.removeFirst(all.count - 400) }; try? JSONEncoder().encode(all).write(to: file) }
    func joined(_ n: String) { guard !all.contains(where: { $0.name == n && $0.out == 0 }) else { return }; all.append(Visit(name: n, start: Date().timeIntervalSince1970, out: 0)); save() }
    func left(_ n: String) { for i in all.indices where all[i].name == n && all[i].out == 0 { all[i].out = Date().timeIntervalSince1970 }; save() }
    func closed() { guard all.contains(where: { $0.out == 0 }) else { return }; for i in all.indices where all[i].out == 0 { all[i].out = Date().timeIntervalSince1970 }; save() }
}

struct VisitsView: View {
    @ObservedObject private var own = Visits.shared
    @ObservedObject private var link = FarLink.shared
    private var all: [Visit] { Server.shared.far ? link.lists.visits : own.all }
    private static func span(_ s: Double) -> String { let m = Int(max(s, 0)) / 60; return m < 60 ? "\(m) min" : "\(m / 60) h \(m % 60) min" }
    private struct Total: Identifiable { let id: String; let time: Double; let count: Int }
    private func totals(_ v: [Visit]) -> [Total] {
        let now = Date().timeIntervalSince1970
        var sum: [String: (Double, Int)] = [:]
        for x in v { let o = sum[x.name] ?? (0, 0), end = x.out > 0 ? x.out : now; sum[x.name] = (o.0 + end - x.start, o.1 + 1) }
        let all: [Total] = sum.map { Total(id: $0.key, time: $0.value.0, count: $0.value.1) }
        return Array(all.sorted { $0.time > $1.time }.prefix(10))
    }
    private func top(_ t: Total, _ most: Double) -> some View {
        HStack(spacing: 13) {
            Avatar(name: t.id, size: 38)
            VStack(alignment: .leading, spacing: 6) { Text(t.id).font(.body.weight(.semibold)); ProgressView(value: min(1, t.time / max(most, 1))) }
            VStack(alignment: .trailing) { Text(Self.span(t.time)).font(.subheadline.monospacedDigit().bold()); Text(t.count == 1 ? "1 visita" : "\(t.count) visitas").font(.caption).foregroundColor(.secondary) }
        }
    }
    private func line(_ x: Visit) -> some View {
        let live = x.out == 0
        return HStack {
            Circle().fill(live ? Color.green : Color.secondary).frame(width: 8, height: 8)
            VStack(alignment: .leading) { Text(x.name); Text(Self.fmt.string(from: Date(timeIntervalSince1970: x.start))).font(.caption).foregroundColor(.secondary) }
            Spacer()
            Text(live ? "jugando" : Self.span(x.out - x.start)).font(.footnote).foregroundColor(live ? Color.green : Color.secondary)
        }
    }
    private static let fmt: DateFormatter = { let f = DateFormatter(); f.locale = Locale(identifier: "es_MX"); f.dateFormat = "d MMM, h:mm a"; return f }()
    var body: some View {
        let v = all, t = totals(v)
        return List {
            if v.isEmpty { Section { Empty(icon: "clock.badge.questionmark", title: "Todavía no hay visitas", text: "Se anotan desde esta versión, cada vez que alguien entra.") } }
            else {
                Section("Más tiempo jugado") { ForEach(t) { x in top(x, t[0].time) } }
                Section("Últimas") { ForEach(Array(v.suffix(80).reversed()), id: \.self) { x in line(x) } }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Visitas").navigationBarTitleDisplayMode(.inline)
        .task { if Server.shared.far { await link.loadLists() } }
    }
}

// MARK: Horario

/// Minutos desde la medianoche. Los días van de lunes (0) a domingo (6).
struct Schedule: Codable, Equatable { var on = false; var from = 16 * 60; var to = 22 * 60; var days: [Int] = Array(0...6) }

/// Enciende y apaga el servidor solo a la hora que se elija.
@MainActor final class Planner {
    static let shared = Planner()
    private var done = -1, loop: Task<Void, Never>?
    private static func now() -> (min: Int, day: Int) { let c = Calendar.current.dateComponents([.hour, .minute, .weekday], from: Date()); return ((c.hour ?? 0) * 60 + (c.minute ?? 0), ((c.weekday ?? 1) + 5) % 7) }
    func start() { guard loop == nil else { return }; loop = Task { while !Task.isCancelled { tick(); try? await Task.sleep(nanoseconds: 15_000_000_000) } } }
    /// Al cambiar la hora no se dispara en ese mismo minuto.
    func changed() { done = Self.now().min; if Prefs.shared.c.plan.on { Keep.shared.on() } else { Keep.shared.off() } }
    private func tick() {
        let p = Prefs.shared.c.plan, s = Server.shared, (n, d) = Self.now()
        guard p.on, !s.remote, n != done else { return }
        done = -1
        // Si termina después de medianoche, el apagado cuenta para el día en que empezó
        if n == p.from, p.days.contains(d) { done = n; if !s.active, s.problem() == nil { s.start(); s.system("Encendido por horario") } }
        else if n == p.to, p.days.contains(p.to <= p.from ? (d + 6) % 7 : d) {
            done = n; guard s.online else { return }
            s.send("say El servidor se apaga en 30 segundos", echo: false)
            Task { try? await Task.sleep(nanoseconds: 30_000_000_000); if s.online, !s.remote { s.system("Apagado por horario"); s.stop() } }
        }
    }
}

struct PlannerView: View {
    @EnvironmentObject private var prefs: Prefs
    private static let names = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"]
    private func day(_ i: Int) -> some View {
        let on = prefs.c.plan.days.contains(i)
        return Button {
            Haptic.tap()
            if on { prefs.c.plan.days.removeAll { $0 == i } } else { prefs.c.plan.days.append(i) }
            Planner.shared.changed()
        } label: {
            Text(String(Self.names[i].prefix(1))).font(.subheadline.bold()).foregroundColor(on ? Color.white : Color.primary).frame(maxWidth: .infinity, minHeight: 38).background(on ? Color.accentColor : Color(.tertiarySystemFill), in: Circle())
        }
        .buttonStyle(Press()).accessibilityLabel(Self.names[i])
    }
    private func time(_ k: WritableKeyPath<Schedule, Int>) -> Binding<Date> {
        Binding(get: { Calendar.current.date(bySettingHour: prefs.c.plan[keyPath: k] / 60, minute: prefs.c.plan[keyPath: k] % 60, second: 0, of: Date()) ?? Date() },
                set: { let c = Calendar.current.dateComponents([.hour, .minute], from: $0); prefs.c.plan[keyPath: k] = (c.hour ?? 0) * 60 + (c.minute ?? 0); Planner.shared.changed() })
    }
    var body: some View {
        List {
            Section { Toggle(isOn: Binding(get: { prefs.c.plan.on }, set: { prefs.c.plan.on = $0; Planner.shared.changed() })) { Row(icon: "clock.fill", color: .indigo, title: "Usar horario", sub: "Se enciende y se apaga solo") } }
                footer: { Text("Antes de apagarse avisa en el chat 30 segundos. Deja CubeHost abierta o en segundo plano y el iPhone cargando.") }
            if prefs.c.plan.on {
                Section {
                    DatePicker(selection: time(\.from), displayedComponents: .hourAndMinute) { Row(icon: "power", color: .green, title: "Encender") }
                    DatePicker(selection: time(\.to), displayedComponents: .hourAndMinute) { Row(icon: "moon.zzz.fill", color: .red, title: "Apagar", sub: prefs.c.plan.to <= prefs.c.plan.from ? "Al día siguiente" : nil) }
                }
                Section("Días") {
                    HStack { ForEach(0..<7, id: \.self) { i in day(i) } }
                }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Horario").navigationBarTitleDisplayMode(.inline)
    }
}
