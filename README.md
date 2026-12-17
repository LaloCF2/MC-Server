# CubeHost · MC-Server

App para Android que convierte tu teléfono en un **servidor de Minecraft Java compatible con Bedrock**.
No necesita Termux: la app instala su propio Java, descarga Paper, Geyser y Floodgate, y los mantiene actualizados.

CubeHost • Hecho por LaloCF · [Telegram](https://t.me/lalo_cf_mods) · [Web](https://lalocf-ports.xubi.org)

---

## Qué hace

| Sección | Funciones |
|---|---|
| **Asistente inicial** | Acepta el EULA, eliges versión de Minecraft, RAM, jugadores y plugins; instala todo con progreso animado. |
| **Inicio** | Iniciar/detener/reiniciar, estado animado, tiempo encendido, TPS, gráfica de RAM y CPU, batería y temperatura, IP para compartir, acciones rápidas. |
| **Consola** | Registro en vivo con colores, búsqueda, filtro de errores, historial de comandos, comandos rápidos, compartir log. |
| **Jugadores** | Conectados (Java / Bedrock), administradores, lista blanca (incluye `fwhitelist` para Bedrock), baneados, modo de juego, curar, expulsar, mensajes. |
| **Plugins** | Instalados (activar/desactivar/borrar/añadir .jar), actualizaciones (Paper, Geyser, Floodgate, Via*, Java) y buscador de Modrinth. |
| **Herramientas** | Editor de `server.properties` con presets para teléfono, mundos y respaldos (importar/exportar .zip), explorador y editor de archivos, prueba de conexión Java/Bedrock, ajustes, ayuda. |

### Actualizaciones automáticas
- Cada 6 horas (aunque la app esté cerrada) revisa Paper (Fill API v3), Geyser/Floodgate (API de GeyserMC), plugins de Modrinth y Java.
- Si el servidor está apagado se instalan al momento; si está encendido se guardan y **se aplican al siguiente arranque**.
- Avisa cuando sale una versión nueva de Minecraft y hace respaldo de los mundos antes de convertirlos.

### Bedrock 26.60+ y NetherNet
Desde Bedrock 26.60 los jugadores entran solo por **NetherNet (WebRTC)**. Geyser necesita la librería nativa
`libdatachannel-java`, que no existe para Android, por eso salía `NetherNet will not start! Cannot identify the JVM's libc`.

- El flujo **Natives WebRTC para Bedrock** (`.github/workflows/natives.yml`) la compila para Android con la misma versión que usa Geyser, todos los días, y la publica en el release `natives`.
- La app la descarga sola y se la pasa a Geyser con `-Dlibdatachannel.native.datachannel-java.path=…`.
- Herramientas → **Diagnóstico** revisa todo y lo arregla con un botón.

### Formas de jugar
1. Misma red Wi-Fi · 2. Zona Wi-Fi del teléfono · 3. Modo en línea de Geyser (sin abrir puertos, Bedrock) ·
4. VPN gratis (Tailscale, ZeroTier, NetBird) · 5. Abrir puertos (TCP+UDP 19132, TCP 25565) ·
**Nombre personalizado** con DuckDNS (ej. `lalocf.duckdns.org`), que la app actualiza sola.

### Otras novedades
Tema claro/oscuro/sistema, avisos en Inicio (batería, restricciones, red, temperatura, espacio), estado de la batería que se actualiza al volver a la app, reglas del juego, respaldos automáticos.

### Qué hace la app para que Bedrock conecte
- Mantiene un **MulticastLock** y **WifiLock** para que el Wi-Fi no descarte los paquetes UDP de Bedrock con la pantalla apagada.
- Ajusta Geyser solo: `auth-type: floodgate`, puerto Bedrock y `command-suggestions: false`.
- Desactiva `enforce-secure-profile` para que Bedrock pueda chatear.
- Incluye una prueba de conexión real (ping de Java por TCP y de Bedrock por UDP/RakNet).

---

## Cómo funciona Java dentro de la app
- Descarga **OpenJDK compilado para Android** del repositorio oficial de Termux (`openjdk-25`, `openjdk-21` u `openjdk-17`) con todas sus dependencias, y lo instala en la carpeta privada de la app.
- Genera un almacén de certificados con los certificados de Android para que Paper pueda descargar archivos de Mojang por HTTPS.
- La app usa `targetSdk 28` (igual que Termux), porque Android solo permite ejecutar programas desde la carpeta de la app con ese target. Por eso se distribuye como APK y no en Play Store. Si eso falla, intenta lanzar Java con `/system/bin/linker64`.

---

## Compilar
El APK se compila solo con **GitHub Actions** en cada push a `main`:

1. Ve a la pestaña **Actions** del repo → *Compilar APK* → el último run.
2. Descarga el artefacto **CubeHost-apk**.
3. Para publicar una versión: crea un tag `v1.0.0` y el APK aparece en *Releases*.

Localmente: `./gradlew assembleRelease` (necesitas JDK 17 y el Android SDK).

### Firma
El repo trae `keystore/cubehost.jks` para que las actualizaciones se instalen encima sin desinstalar.
Si quieres tu propia llave privada, agrega estos *secrets* en GitHub: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

---

## Requisitos
- Android 8.0 o superior, de preferencia ARM64 y 6 GB de RAM o más.
- Internet para la primera instalación (unos 150–250 MB).

## Problemas comunes
- **Código 137 / 9**: Android cerró el proceso. Quita la optimización de batería y en Android 12+ desactiva las restricciones de procesos secundarios (en Opciones de desarrollador o con
  `adb shell settings put global settings_enable_monitor_phantom_procs false`).
- **Bedrock no entra**: mismo Wi-Fi, agregar el servidor a mano con IP y puerto 19132, y Geyser actualizado.

---

No es un producto oficial de Minecraft. No está aprobado ni asociado con Mojang o Microsoft.
