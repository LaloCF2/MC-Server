import SwiftUI

struct Nav<C: View>: View {
    @ViewBuilder var content: () -> C
    var body: some View {
        if #available(iOS 16.0, *) { NavigationStack { content() } } else { NavigationView { content() }.navigationViewStyle(.stack) }
    }
}

extension View {
    /// Vidrio de iOS 26 en adelante; material esmerilado en los anteriores.
    @ViewBuilder func glass(_ r: CGFloat = 26, tint: Color? = nil) -> some View {
        #if !LINT
        if #available(iOS 26.0, *) {
            if let t = tint { self.glassEffect(.regular.tint(t.opacity(0.28)), in: .rect(cornerRadius: r)) } else { self.glassEffect(.regular, in: .rect(cornerRadius: r)) }
        } else { frosted(r, tint) }
        #else
        frosted(r, tint)
        #endif
    }
    private func frosted(_ r: CGFloat, _ tint: Color?) -> some View {
        self.background((tint ?? .clear).opacity(0.18), in: RoundedRectangle(cornerRadius: r, style: .continuous))
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: r, style: .continuous))
    }
    @ViewBuilder func half() -> some View {
        if #available(iOS 16.0, *) { self.presentationDetents([.medium, .large]).presentationDragIndicator(.visible) } else { self }
    }
    @ViewBuilder func numeric() -> some View { if #available(iOS 16.0, *) { self.contentTransition(.numericText()) } else { self } }
    @ViewBuilder func clearList() -> some View { if #available(iOS 16.0, *) { self.scrollContentBackground(.hidden) } else { self } }
    func hideKeyboard() { UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil) }
}

/// Fondo suave que cambia con el estado del servidor.
struct Backdrop: View {
    let tint: Color
    private var plain: some View { LinearGradient(colors: [tint.opacity(0.35), .cyan.opacity(0.12), .clear], startPoint: .topLeading, endPoint: .center) }
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        ZStack {
            Color(.systemGroupedBackground)
            #if !LINT
            if #available(iOS 18.0, *) {
                MeshGradient(width: 3, height: 3, points: [[0, 0], [0.5, 0], [1, 0], [0, 0.45], [0.6, 0.35], [1, 0.5], [0, 1], [0.5, 1], [1, 1]],
                             colors: [tint.opacity(0.55), .cyan.opacity(0.35), tint.opacity(0.25), .indigo.opacity(0.18), tint.opacity(0.3), .clear, .clear, .clear, .clear])
                    .opacity(scheme == .dark ? 0.75 : 0.6)
            } else { plain }
            #else
            plain
            #endif
        }
        .ignoresSafeArea()
        .animation(.easeInOut(duration: 1.2), value: tint)
    }
}

/// Iconos de Minecraft (espada, pico, poción…) dibujados con trazos; los demás son SF Symbols.
struct GameIcon: Shape {
    let name: String
    private static var cache: [String: Path] = [:]
    static func even(_ n: String) -> Bool { GameData.shared.icons[n]?.hasPrefix("E") ?? false }
    private static func base(_ n: String) -> Path {
        if let p = cache[n] { return p }
        var p = Path(), i = 0
        let t = (GameData.shared.icons[n] ?? "").split(separator: " ")
        func pt() -> CGPoint { defer { i += 2 }; return i + 1 < t.count ? CGPoint(x: Double(t[i]) ?? 0, y: Double(t[i + 1]) ?? 0) : .zero }
        while i < t.count {
            let c = t[i]; i += 1
            switch c {
            case "M": p.move(to: pt())
            case "L": p.addLine(to: pt())
            case "C": let a = pt(), b = pt(), e = pt(); p.addCurve(to: e, control1: a, control2: b)
            case "Q": let a = pt(), e = pt(); p.addQuadCurve(to: e, control: a)
            case "Z": p.closeSubpath()
            default: break
            }
        }
        cache[n] = p
        return p
    }
    func path(in r: CGRect) -> Path {
        let k = min(r.width, r.height) / 24
        return Self.base(name).applying(CGAffineTransform(a: k, b: 0, c: 0, d: k, tx: r.minX, ty: r.minY))
    }
}

/// Icono blanco sobre cuadrito de color, como en Ajustes de iOS.
struct Badge: View {
    let icon: String; let color: Color; var size: CGFloat = 30
    init(_ i: String, _ c: Color, size: CGFloat = 30) { icon = i; color = c; self.size = size }
    var body: some View {
        Group {
            if icon.hasPrefix("mc.") { GameIcon(name: String(icon.dropFirst(3))).fill(.white, style: FillStyle(eoFill: GameIcon.even(String(icon.dropFirst(3))))).frame(width: size * 0.62, height: size * 0.62) }
            else { Image(systemName: icon).font(.system(size: size * 0.5, weight: .semibold)).foregroundColor(.white) }
        }
        .frame(width: size, height: size)
            .background(LinearGradient(colors: [color.opacity(0.82), color], startPoint: .top, endPoint: .bottom), in: RoundedRectangle(cornerRadius: size * 0.24, style: .continuous))
            .accessibilityHidden(true)
    }
}

struct Row: View {
    let icon: String; let color: Color; let title: String; var sub: String? = nil; var value: String? = nil
    var body: some View {
        HStack(spacing: 13) {
            Badge(icon, color)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).foregroundColor(.primary)
                if let s = sub, !s.isEmpty { Text(s).font(.footnote).foregroundColor(.secondary) }
            }
            Spacer(minLength: 6)
            if let v = value { Text(v).foregroundColor(.secondary).multilineTextAlignment(.trailing) }
        }
        .padding(.vertical, 2)
    }
}

struct Press: ButtonStyle {
    func makeBody(configuration c: Configuration) -> some View {
        c.label.scaleEffect(c.isPressed ? 0.93 : 1).opacity(c.isPressed ? 0.85 : 1).animation(.spring(response: 0.28, dampingFraction: 0.6), value: c.isPressed)
    }
}

/// Botón redondo como los del Centro de Control.
struct Round: View {
    let icon: String; let title: String; var tint: Color = .accentColor; var on = false; let action: () -> Void
    init(_ title: String, _ icon: String, _ tint: Color = .accentColor, on: Bool = false, action: @escaping () -> Void) { self.icon = icon; self.title = title; self.tint = tint; self.on = on; self.action = action }
    var body: some View {
        Button(action: action) {
            VStack(spacing: 7) {
                Image(systemName: icon).font(.system(size: 23, weight: .semibold)).foregroundColor(on ? .white : tint).frame(width: 60, height: 60)
                    .background(Circle().fill(on ? tint : tint.opacity(0.16)))
                Text(title).font(.caption).foregroundColor(.primary).multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.8).frame(height: 32, alignment: .top)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(Press())
        .accessibilityLabel(title)
    }
}
struct Rounds<C: View>: View {
    var min: CGFloat = 74
    @ViewBuilder var content: () -> C
    var body: some View { LazyVGrid(columns: [GridItem(.adaptive(minimum: min), spacing: 6, alignment: .top)], spacing: 10, content: content) }
}

/// Mosaico de color como los de la app Atajos.
struct Tile: View {
    let icon: String; let title: String; let color: Color
    var body: some View {
        VStack(alignment: .leading) {
            Image(systemName: icon).font(.system(size: 24, weight: .semibold))
            Spacer(minLength: 10)
            Text(title).font(.subheadline.weight(.semibold)).lineLimit(2).multilineTextAlignment(.leading).minimumScaleFactor(0.85)
        }
        .foregroundColor(.white).frame(maxWidth: .infinity, minHeight: 92, alignment: .leading).padding(14)
        .background(LinearGradient(colors: [color.opacity(0.78), color], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

struct Card<C: View>: View {
    var title: String? = nil; var icon: String? = nil; var tint: Color? = nil
    @ViewBuilder var content: () -> C
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let t = title {
                HStack(spacing: 8) { if let i = icon { Image(systemName: i).foregroundColor(tint ?? .accentColor) }; Text(t) }.font(.headline)
            }
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading).padding(18).glass()
    }
}

/// Anillos como los de Actividad: RAM, procesador y velocidad del juego.
struct Rings: View {
    let values: [(Double, Color)]
    var width: CGFloat = 17
    var body: some View {
        ZStack {
            ForEach(values.indices, id: \.self) { i in
                let v = min(max(values[i].0, 0), 1), c = values[i].1
                ZStack {
                    Circle().stroke(c.opacity(0.18), lineWidth: width)
                    Circle().trim(from: 0, to: v).stroke(AngularGradient(colors: [c.opacity(0.65), c], center: .center, startAngle: .degrees(0), endAngle: .degrees(360 * max(v, 0.05))), style: StrokeStyle(lineWidth: width, lineCap: .round))
                        .rotationEffect(.degrees(-90)).shadow(color: c.opacity(0.35), radius: 4).opacity(v < 0.005 ? 0 : 1)
                }
                .padding(CGFloat(i) * (width + 4) + width / 2)
            }
        }
        .animation(.spring(response: 0.9, dampingFraction: 0.85), value: values.map { $0.0 })
    }
}

struct Empty: View {
    let icon: String; let title: String; let text: String
    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: icon).font(.system(size: 46)).foregroundColor(.secondary)
            Text(title).font(.title3.bold())
            Text(text).font(.subheadline).foregroundColor(.secondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity).padding(28)
    }
}

struct Big: View {
    let title: String; let icon: String; var tint: Color = .accentColor; var busy = false; let action: () -> Void
    init(_ t: String, _ i: String, _ c: Color = .accentColor, busy: Bool = false, action: @escaping () -> Void) { title = t; icon = i; tint = c; self.busy = busy; self.action = action }
    var body: some View {
        Button(action: action) {
            HStack(spacing: 9) { if busy { ProgressView().tint(.white) } else { Image(systemName: icon) }; Text(title) }
                .font(.headline).foregroundColor(.white).frame(maxWidth: .infinity, minHeight: 52)
                .background(tint, in: Capsule())
        }
        .buttonStyle(Press()).disabled(busy)
    }
}

struct Share: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: items, applicationActivities: nil) }
    func updateUIViewController(_ v: UIActivityViewController, context: Context) {}
}
struct ShareItem: Identifiable { let id = UUID(); let items: [Any] }

/// Aviso de "enciende el servidor" en las pantallas que mandan comandos.
struct OfflineNote: View {
    @ObservedObject private var s = Server.shared
    var body: some View {
        if !s.online {
            Section {
                HStack(spacing: 12) {
                    Image(systemName: "bolt.slash.fill").foregroundColor(.orange)
                    Text(s.active ? "Espera a que esté en línea para usar esto" : s.remote && !s.far ? "Conéctate al servidor para usar esto" : "Enciende el servidor para usar esto").font(.subheadline)
                    Spacer()
                    if !s.active { Button(s.remote && !s.far ? "Conectar" : "Encender") { s.start() }.font(.subheadline.bold()) } else { ProgressView() }
                }
            }
        }
    }
}

/// Elegir a quién se aplica algo.
struct WhoPicker: View {
    @Binding var who: String
    var everyone = true; var spawn = false
    @ObservedObject private var s = Server.shared
    var label: String { who == "@a" ? "Todos los conectados" : who.isEmpty ? "El spawn del mundo" : who }
    var body: some View {
        Menu {
            if everyone { Button { who = "@a" } label: { Label("Todos los conectados", systemImage: "person.3.fill") } }
            if spawn { Button { who = "" } label: { Label("El spawn del mundo", systemImage: "house.fill") } }
            ForEach(s.players) { p in Button { who = p.name } label: { Label(p.name, systemImage: "person.fill") } }
            if s.players.isEmpty { Text("No hay nadie conectado") }
        } label: {
            HStack { Row(icon: who == "@a" ? "person.3.fill" : who.isEmpty ? "house.fill" : "person.fill", color: .blue, title: label, sub: spawn ? "Dónde se aplica" : "A quién"); Image(systemName: "chevron.up.chevron.down").foregroundColor(.secondary).font(.footnote) }
        }
    }
}
