import XCTest

/// Recorre la app en el simulador, enciende el servidor de verdad y guarda capturas en /tmp/capturas-ios.
final class Pruebas: XCTestCase {
    private var n = 0
    private let dir = ProcessInfo.processInfo.environment["CAPTURAS"] ?? "/tmp/capturas-ios"
    private var app = XCUIApplication()
    override func setUp() { continueAfterFailure = true; try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true) }
    private func shot(_ name: String) {
        usleep(700_000); n += 1
        try? app.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: String(format: "%@/%@%02d_%@.png", dir, prefix, n, name)))
    }
    private var prefix = ""
    private func log(_ s: String) { NSLog("PRUEBA %@", s) }
    /// Puede haber otro botón igual en una pestaña que no se ve: se busca el que sí se puede tocar.
    private func visible(_ s: String) -> XCUIElement? {
        let p = NSPredicate(format: "label == %@ OR label BEGINSWITH %@ OR label BEGINSWITH %@", s, s + ",", s + " (")
        for q in [app.buttons, app.staticTexts, app.switches, app.cells] {
            let m = q.matching(p)
            for k in 0..<min(m.count, 6) { let e = m.element(boundBy: k); if e.exists, e.isHittable { return e } }
        }
        return nil
    }
    @discardableResult private func tap(_ s: String, wait: Double = 4) -> Bool {
        let end = Date().addingTimeInterval(wait)
        repeat { if let e = visible(s) { e.tap(); return true }; usleep(400_000) } while Date() < end
        for _ in 0..<7 { app.swipeUp(velocity: .slow); if let e = visible(s) { e.tap(); return true } }
        for _ in 0..<9 { app.swipeDown(); if let e = visible(s) { e.tap(); return true } }
        log("FALLA no encontré \(s)"); XCTFail("no encontré \(s)"); shot("falla_\(s)"); return false
    }
    private func back() { let b = app.navigationBars.buttons.firstMatch; if b.exists { b.tap(); usleep(500_000) } }
    private func tab(_ s: String) { let b = app.tabBars.buttons[s]; if b.waitForExistence(timeout: 3) { b.tap() } else { tap(s) }; usleep(500_000) }
    private func scroll(_ name: String, _ k: Int) { shot(name); for i in 0..<k { app.swipeUp(); shot("\(name)_\(i + 2)") } }

    func test1SinJailbreak() {
        prefix = "a"; app.launchEnvironment = ["CUBE_LOCKED": "1"]; app.launch()
        shot("bienvenida_bloqueada")
        XCTAssertFalse(app.buttons["Crear servidor aquí"].exists, "sin jailbreak no debe ofrecer el servidor local")
        tap("Controlar un servidor"); shot("control_remoto")
        let ip = app.textFields.firstMatch; ip.tap(); ip.typeText("127.0.0.1"); let pw = app.textFields["Contraseña"].firstMatch; pw.tap(); pw.typeText("prueba123")
        shot("control_datos"); tap("Listo")
        let on = app.staticTexts["En línea"].waitForExistence(timeout: 30); log(on ? "OK control remoto conectado" : "FALLA control remoto"); XCTAssertTrue(on); sleep(3); shot("remoto_en_linea")
        tab("Consola"); let f = app.textFields.firstMatch; f.tap(); f.typeText("list\n"); sleep(2)
        let ans = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'players online'")).firstMatch.waitForExistence(timeout: 5); log(ans ? "OK el servidor remoto contesta" : "FALLA el remoto no contesta"); shot("remoto_consola")
        tab("Herramientas"); shot("remoto_herramientas"); app.terminate()
    }

    func test2Completo() {
        prefix = "b"; app.launch(); shot("bienvenida")
        guard tap("Crear servidor aquí", wait: 15) else { return }
        shot("preparar"); tap("Descargar"); shot("descargando")
        XCTAssertTrue(app.buttons["Empezar"].waitForExistence(timeout: 240), "descarga"); 
        app.switches.firstMatch.tap(); if app.switches.firstMatch.value as? String == "0" { app.switches.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap() }
        shot("listo"); tap("Empezar"); shot("inicio"); app.swipeUp(); shot("inicio_2"); app.swipeUp(); shot("inicio_3"); app.swipeDown(); app.swipeDown()
        // Lo que pasó en un iPhone de verdad: el primer encendido se corta mientras se crea el mundo y después ya no abre
        app.terminate(); app.launchEnvironment = ["CUBE_CORTAR": "1"]; app.launch(); sleep(2)
        app.buttons["encender"].firstMatch.tap(); sleep(3); shot("encendiendo")
        var cut = false
        for _ in 0..<150 { if app.staticTexts["Apagado"].exists { cut = true; break }; sleep(2) }
        log(cut ? "OK se cortó creando el mundo" : "FALLA no se cortó"); shot("cortado")
        app.terminate(); app.launchEnvironment = ["CUBE_SIN_MARCA": "1"]; app.launch(); sleep(3)
        app.buttons["encender"].firstMatch.tap()
        var on = false
        for _ in 0..<180 { if app.staticTexts["En línea"].exists { on = true; break }; if app.alerts.firstMatch.exists { break }; sleep(5) }
        if app.alerts.firstMatch.exists { shot("alerta"); app.alerts.buttons.firstMatch.tap() }
        log(on ? "OK servidor en línea" : "FALLA el servidor no encendió"); XCTAssertTrue(on)
        sleep(4); shot("en_linea")
        tab("Consola"); shot("consola")
        let fixed = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'quedó a medias'")).firstMatch
        for _ in 0..<14 where !fixed.exists { app.swipeDown(velocity: .fast) }
        log(fixed.exists ? "OK el mundo a medias se reparó solo" : "AVISO no se vio el mensaje de reparación"); shot("reparado"); tap("Problemas"); shot("problemas"); app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'En vivo'")).firstMatch.tap()
        let f = app.textFields.firstMatch; f.tap(); f.typeText("list\n"); sleep(2); shot("consola_comando")
        let ans = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'players online'")).firstMatch.waitForExistence(timeout: 5)
        log(ans ? "OK contesta comandos" : "FALLA no contestó list"); XCTAssertTrue(ans)
        tab("Jugadores"); shot("jugadores")
        tab("Herramientas"); scroll("herramientas", 1); app.swipeDown()
        tap("Control del mundo"); sleep(2); scroll("mundo", 3); app.swipeDown(velocity: .fast); app.swipeDown(velocity: .fast); app.swipeDown(velocity: .fast)
        tap("Buscar el más cercano"); let fnd = app.staticTexts.matching(NSPredicate(format: "label CONTAINS ' bloques' AND label BEGINSWITH 'Aldea'")).firstMatch.waitForExistence(timeout: 30); log(fnd ? "OK encuentra una aldea" : "FALLA no encontró aldea"); shot("aldea"); back()
        tap("Reglas del juego"); sleep(6); scroll("reglas", 1); back()
        tap("Protección"); sleep(2); scroll("proteccion", 1); back()
        tap("Forja"); shot("forja"); tap("Encantamientos"); shot("encantamientos"); tap("Listo"); tap("Objeto"); shot("objetos"); tap("Cerrar")
        app.swipeDown(); tap("Kits"); shot("kits"); tap("Guerrero"); shot("kit"); tap("Cerrar"); app.swipeDown(); tap("Efectos"); shot("efectos"); back()
        tap("Arena PvP"); scroll("arena", 1); back()
        tap("Comandos"); shot("comandos"); back()
        tap("Plugins"); shot("plugins"); tap("Buscar"); sleep(1); shot("plugins_buscar"); back()
        tap("Mundos y respaldos"); tap("Respaldar ahora"); sleep(14); shot("mundos"); back()
        tap("Propiedades"); shot("propiedades"); back(); tap("Archivos"); shot("archivos"); back()
        tab("Ajustes"); scroll("ajustes", 1); app.swipeDown(); tap("Energía y RAM"); shot("energia"); back()
        tab("Servidor"); app.buttons["encender"].firstMatch.tap(); shot("apagar"); tap("Guardar y apagar")
        let off = app.staticTexts["Apagado"].waitForExistence(timeout: 60); log(off ? "OK se apaga bien" : "FALLA no se apagó"); shot("apagado"); XCTAssertTrue(on)
        // Convertidor: el mundo del servidor a Bedrock, con el Java del iPhone
        tab("Herramientas"); shot("herramientas_final"); tap("Convertidor"); sleep(1); shot("convertidor")
        tap("Preparar el convertidor"); let ready = app.buttons["Convertir"].waitForExistence(timeout: 150); log(ready ? "OK convertidor preparado" : "FALLA convertidor no se preparó"); shot("convertidor_listo")
        if ready { tap("Convertir"); sleep(6); shot("convirtiendo"); let done = app.buttons["Abrir en Minecraft"].waitForExistence(timeout: 400); log(done ? "OK mundo convertido a Bedrock" : "FALLA no convirtió"); XCTAssertTrue(done); app.swipeUp(); shot("convertido") }
        back()
    }

    func test4Contenido() {
        prefix = "d"; app.launch(); tab("Herramientas"); tap("Terrenos y texturas"); shot("terrenos")
        app.buttons["Obtener"].firstMatch.tap(); let got = app.images["checkmark.circle.fill"].firstMatch.waitForExistence(timeout: 60) || app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH 'En \"'")).firstMatch.exists; log(got ? "OK terreno instalado" : "FALLA terreno"); shot("terreno_puesto"); tap("Texturas"); shot("texturas"); back()
        tap("Skins"); shot("skins"); back(); tap("Webs"); shot("webs"); tap("Mapa de la semilla"); sleep(12); shot("web"); back(); sleep(2); back(); sleep(1)
        tap("Mundos y respaldos"); shot("mundos"); tap("Mundo nuevo"); shot("mundo_nuevo"); tap("Cancelar"); back()
        tap("Diagnóstico y ayuda"); shot("diagnostico"); tap("Ayuda"); shot("ayuda"); back(); back()
        tab("Ajustes"); shot("ajustes"); app.swipeUp(); shot("ajustes_2"); app.swipeUp(); shot("ajustes_3"); app.swipeDown(velocity: .fast); app.swipeDown(velocity: .fast)
        tap("Automático"); shot("automatico"); app.switches.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); shot("automatico_saludo"); app.swipeUp(); shot("automatico_2"); back()
        tap("Nombre e icono"); shot("nombre"); back(); tap("Bedrock"); shot("bedrock"); back(); tap("Horario"); app.switches.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); shot("horario"); app.switches.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); back()
        tap("Ajuste fino"); app.switches.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); shot("ajuste_fino"); back()
    }

    /// Este aparato controla un servidor que está en otro lado (lo hace .github/test/control.py servir).
    func test5Controlar() {
        prefix = "e"; app.launchEnvironment = ["CUBE_LOCKED": "1", "CUBE_ENLACE": ProcessInfo.processInfo.environment["ENLACE"] ?? ""]; app.launch()
        let ask = app.alerts.buttons["Conectar"]; XCTAssertTrue(ask.waitForExistence(timeout: 20)); shot("enlace"); ask.tap()
        let on = app.staticTexts["Conectado a distancia"].waitForExistence(timeout: 40); log(on ? "OK se conecta a distancia" : "FALLA no se conecta a distancia"); XCTAssertTrue(on); shot("conectado")
        app.buttons["encender"].firstMatch.tap(); let up = app.staticTexts["En línea"].waitForExistence(timeout: 30); log(up ? "OK enciende el otro aparato" : "FALLA no encendió el otro"); sleep(5); shot("en_linea")
        tab("Consola"); let f = app.textFields.firstMatch; f.tap(); f.typeText("list\n"); let ans = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'players online'")).firstMatch.waitForExistence(timeout: 10); log(ans ? "OK la consola del otro contesta" : "FALLA la consola del otro no contesta"); shot("consola")
        tab("Jugadores"); shot("jugadores"); tab("Herramientas"); shot("herramientas"); tap("Chat"); shot("chat"); back()
        tab("Ajustes"); shot("ajustes"); tap("Control a distancia"); shot("distancia"); back(); tab("Servidor")
        app.buttons["encender"].firstMatch.tap(); tap("Guardar y apagar"); let off = app.staticTexts["Apagado"].waitForExistence(timeout: 20); log(off ? "OK apaga el otro aparato" : "FALLA no apagó el otro"); shot("apagado")
    }

    /// Este aparato se queda con el servidor y otro lo enciende y lo apaga (control.py probar).
    func test6DejarEnCasa() {
        prefix = "f"; app.launchEnvironment = ["CUBE_CODIGO": dir + "/codigo.txt"]; app.launch(); sleep(3)
        tab("Ajustes"); tap("Control a distancia"); shot("casa"); tap("Agregar aparato"); let f = app.textFields.firstMatch; f.tap(); f.typeText("Mi Samsung"); shot("nombre"); tap("Crear código"); sleep(2); shot("qr"); tap("Listo"); shot("lista"); back(); tab("Servidor")
        var on = false, off = false
        for _ in 0..<300 { if app.staticTexts["En línea"].exists { on = true; break }; sleep(2) }
        log(on ? "OK otro aparato lo encendió" : "FALLA nadie lo encendió"); shot("encendido_por_otro"); XCTAssertTrue(on)
        for _ in 0..<150 { if app.staticTexts["Apagado"].exists { off = true; break }; sleep(2) }
        log(off ? "OK otro aparato lo apagó" : "FALLA nadie lo apagó"); shot("apagado_por_otro")
    }

    /// Entrar desde fuera de casa: modo en línea y puerto del módem (el módem lo hace control.py).
    func test7Amigos() {
        prefix = "g"; app.launchEnvironment = ["CUBE_IGD": "127.0.0.1"]; app.launch(); sleep(3)
        tap("Jugar con amigos de otros lugares"); shot("amigos")
        func flip(_ id: String) { let s = app.switches[id].firstMatch; for _ in 0..<4 where !s.isHittable { app.swipeUp(velocity: .slow) }; s.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); sleep(1) }
        flip("en_linea"); flip("puerto")
        let open = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Listo. Tus amigos entran'")).firstMatch.waitForExistence(timeout: 20); log(open ? "OK el módem abrió el puerto" : "FALLA el módem no abrió el puerto"); XCTAssertTrue(open); shot("puerto")
        app.swipeDown(); app.swipeDown(); if app.segmentedControls.buttons["Puerto abierto"].exists { app.segmentedControls.buttons["Puerto abierto"].tap() }; tap("QR"); shot("qr_amigos"); tap("Ocultar")
        tap("Pestaña Amigos"); shot("xbox"); back(); tap("VPN gratis"); shot("vpn"); back(); app.swipeDown(); app.swipeDown(); back()
        app.buttons["encender"].firstMatch.tap(); var on = false
        for _ in 0..<150 { if app.staticTexts["En línea"].exists { on = true; break }; sleep(3) }
        log(on ? "OK enciende con el modo en línea" : "FALLA no enciende con el modo en línea"); XCTAssertTrue(on); sleep(20); shot("en_linea")
        tap("Más formas de entrar"); sleep(1); shot("amigos_en_linea"); let dir = app.staticTexts["direccion"].firstMatch; log("AVISO dirección: \(dir.exists ? dir.label : "ninguna")"); app.swipeUp(); shot("amigos_en_linea_2"); app.swipeDown(); back()
        app.buttons["encender"].firstMatch.tap(); tap("Guardar y apagar"); let off = app.staticTexts["Apagado"].waitForExistence(timeout: 60); log(off ? "OK se apaga" : "FALLA no se apagó"); sleep(6)
    }

    func test3Oscuro() {
        prefix = "c"; app.launch(); shot("oscuro_inicio"); tab("Herramientas"); shot("oscuro_herramientas"); tap("Forja"); shot("oscuro_forja"); tap("Objeto"); shot("oscuro_objetos"); tap("Cerrar"); tab("Consola"); shot("oscuro_consola"); tab("Ajustes"); shot("oscuro_ajustes")
    }
}
