import SwiftUI

struct ConsoleView: View {
    @ObservedObject private var s = Server.shared
    @ObservedObject private var d = Doctor.shared
    @ObservedObject private var router = Router.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var filter = 0
    @State private var search = ""
    @State private var cmd = ""
    @State private var follow = true
    @State private var mark: Int?
    @State private var share: ShareItem?
    @State private var history: [String] = []
    private static let filters = ["Todo", "Errores", "Avisos", "Bedrock", "Comandos"]
    private static let tips = ["list", "tps", "say ", "time set day", "gamemode creative ", "tp ", "give ", "op ", "whitelist add ", "geyser list", "plugins", "save-all"]

    private var shown: [LogLine] {
        s.lines.filter { l in
            let k: Bool
            switch filter { case 1: k = l.level == .error; case 2: k = l.level == .warn; case 3: k = l.level == .bedrock; case 4: k = l.level == .cmd; default: k = true }
            return k && (search.isEmpty || l.text.localizedCaseInsensitiveContains(search))
        }
    }
    var body: some View {
        Nav {
            VStack(spacing: 0) {
                Picker("", selection: $router.problems) { Text("En vivo").tag(false); Text(d.worth.isEmpty ? "Problemas" : "Problemas (\(d.worth.count))").tag(true) }.pickerStyle(.segmented).padding(.horizontal, 16).padding(.bottom, 8)
                if router.problems { problems } else { live }
            }
            .background(Color(.systemGroupedBackground).ignoresSafeArea())
            .navigationTitle("Consola").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Menu {
                        Picker("Mostrar", selection: $filter) { ForEach(Self.filters.indices, id: \.self) { Text(Self.filters[$0]).tag($0) } }
                        Toggle("Seguir lo más nuevo", isOn: $follow)
                    } label: { Image(systemName: filter == 0 ? "line.3.horizontal.decrease.circle" : "line.3.horizontal.decrease.circle.fill") }.accessibilityLabel("Filtrar")
                    Button { share = ShareItem(items: [s.lines.map(\.text).joined(separator: "\n")]) } label: { Image(systemName: "square.and.arrow.up") }.disabled(s.lines.isEmpty).accessibilityLabel("Compartir")
                }
            }
        }
        .sheet(item: $share) { Share(items: $0.items) }
    }

    private var live: some View {
        VStack(spacing: 0) {
            if s.state == .starting { HStack(spacing: 10) { ProgressView(); Text(s.stage).font(.footnote.weight(.medium)); Spacer() }.padding(.horizontal, 18).padding(.bottom, 8) }
            if s.lines.isEmpty { Spacer(); Empty(icon: "terminal", title: "Nada por ahora", text: "Aquí sale lo que dice el servidor en cuanto lo enciendas."); Spacer() }
            else {
                ScrollViewReader { p in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 5) {
                            ForEach(shown) { l in line(l) }
                        }
                        .padding(12)
                    }
                    .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                    .padding(.horizontal, 12)
                    .onChange(of: s.lines.last?.id) { id in if follow, mark == nil, let i = shown.last?.id ?? id { p.scrollTo(i, anchor: .bottom) } }
                    .onChange(of: mark) { m in if let m = m { withAnimation { p.scrollTo(m, anchor: .center) } } }
                    .onAppear { if let m = mark { p.scrollTo(m, anchor: .center) } else if let i = shown.last?.id { p.scrollTo(i, anchor: .bottom) } }
                }
            }
            if !cmd.isEmpty || s.online { tips }
            HStack(spacing: 8) {
                TextField("Escribe un comando", text: $cmd).textInputAutocapitalization(.never).disableAutocorrection(true).font(.system(.body, design: .monospaced)).submitLabel(.send).onSubmit(send)
                    .padding(.horizontal, 16).padding(.vertical, 11).glass(24)
                Button(action: send) { Image(systemName: "arrow.up").font(.headline).foregroundColor(.white).frame(width: 44, height: 44).background(cmd.trimmed.isEmpty ? Color.gray : Color.accentColor, in: Circle()) }.disabled(cmd.trimmed.isEmpty).buttonStyle(Press()).accessibilityLabel("Enviar")
            }
            .padding(.horizontal, 12).padding(.vertical, 10)
        }
    }
    private func line(_ l: LogLine) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Text("\(l.num)").font(.system(size: 10, design: .monospaced)).foregroundColor(.secondary).frame(width: 30, alignment: .trailing)
            Text(l.text).font(.system(size: CGFloat(prefs.c.consoleFont), design: .monospaced)).foregroundColor(l.level.color).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 1).background(mark == l.id ? Color.yellow.opacity(0.3) : .clear, in: RoundedRectangle(cornerRadius: 6)).id(l.id)
    }
    private var tips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach((history + Self.tips).filter { cmd.isEmpty || $0.hasPrefix(cmd) && $0 != cmd }.prefix(12), id: \.self) { t in
                    Button(t.trimmed) { cmd = t; Haptic.tap() }.font(.footnote.monospaced()).padding(.horizontal, 12).padding(.vertical, 7).background(Color.accentColor.opacity(0.13), in: Capsule())
                }
            }
            .padding(.horizontal, 14).padding(.top, 8)
        }
    }
    private func send() {
        let c = cmd.trimmed
        guard !c.isEmpty, s.run(c) else { return }
        history = [c] + history.filter { $0 != c }.prefix(9); cmd = ""; mark = nil; follow = true
    }

    private var problems: some View {
        List {
            if d.worth.isEmpty { Section { Empty(icon: "checkmark.seal.fill", title: "Todo en orden", text: "Si algo falla, aquí sale en qué línea fue, qué significa y cómo se arregla.") } }
            if !s.remote, !d.worth.isEmpty || s.state == .failed {
                Section { Button { share = ShareItem(items: [Report.file()]) } label: { Row(icon: "square.and.arrow.up.fill", color: .blue, title: "Compartir informe", sub: "Un archivo con el error completo, para pedir ayuda") } }
            }
            ForEach(d.worth) { i in Section { IssueRow(i: i) { filter = 0; search = ""; follow = false; mark = i.lineId; router.problems = false } } }
            if !d.notes.isEmpty { Section("Avisos normales, no hay que hacer nada") { ForEach(d.notes) { n in Row(icon: "info", color: .gray, title: n.title, sub: n.meaning, value: n.count > 1 ? "×\(n.count)" : nil) } } }
        }
        .listStyle(.insetGrouped)
    }
}

struct IssueRow: View {
    let i: Issue; let show: () -> Void
    @State private var open = false
    var body: some View {
        DisclosureGroup(isExpanded: $open) {
            VStack(alignment: .leading, spacing: 12) {
                block("Qué significa", i.meaning, "text.magnifyingglass"); block("Cómo se arregla", i.solution, "wrench.and.screwdriver.fill")
                Text(i.text).font(.system(size: 11, design: .monospaced)).foregroundColor(.secondary).lineLimit(16).textSelection(.enabled).padding(10).frame(maxWidth: .infinity, alignment: .leading).background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12))
                Button(action: show) { Label("Ver en la consola", systemImage: "terminal") }.buttonStyle(.borderless).font(.subheadline.bold())
            }
            .padding(.vertical, 6)
        } label: {
            HStack(spacing: 12) {
                Badge(i.grade.icon, i.grade.color, size: 34)
                VStack(alignment: .leading, spacing: 2) { Text(i.title).font(.subheadline.bold()).foregroundColor(.primary); if i.title.hasSuffix("del servidor") || i.title == "Advertencia" { Text(i.detail.first ?? i.text).font(.caption).foregroundColor(.secondary).lineLimit(2) }; Text("Línea \(i.line) · \(i.source)" + (i.count > 1 ? " · se repitió \(i.count) veces" : "")).font(.caption).foregroundColor(.secondary) }
            }
        }
    }
    private func block(_ t: String, _ s: String, _ ic: String) -> some View {
        VStack(alignment: .leading, spacing: 3) { Label(t, systemImage: ic).font(.caption.bold()).foregroundColor(.accentColor); Text(s).font(.subheadline) }
    }
}
