# CubeHost · MC-Server

App para **Android** y **iPhone** que convierte tu teléfono en un **servidor de Minecraft Java compatible con Bedrock**.
No necesita Termux: trae o instala su propio Java, descarga Paper, Geyser y Floodgate, y los mantiene actualizados.

- **Android** (`app/`): Kotlin y Jetpack Compose. Se compila con *Compilar APK*.
- **iPhone** (`ios/`): Swift y SwiftUI, con diseño propio de iOS. Se compila con *Compilar IPA*. El servidor corre en el iPhone **solo con jailbreak o TrollStore**; sin eso, la app sirve de control remoto.

CubeHost • Hecho por LaloCF

---

## Qué hace

| Sección | Funciones |
|---|---|
| **Asistente inicial** | Acepta el EULA, eliges versión de Minecraft, RAM, jugadores y plugins; instala todo con progreso animado. |
| **Inicio** | Iniciar/detener/reiniciar, estado animado, tiempo encendido, TPS, gráfica de RAM y CPU, batería y temperatura, IP para compartir, acciones rápidas. |
| **Consola** | Registro en vivo con número de línea, filtros, búsqueda, historial y compartir. Pestaña **Problemas**: explica en español cada error o advertencia, en qué línea está, cuántas veces salió y cómo se arregla. |
| **Jugadores** | Conectados (Java / Bedrock), administradores, lista blanca (incluye `fwhitelist` para Bedrock), baneados, modo de juego, curar, expulsar, mensajes. |
| **Plugins** | Instalados (activar/desactivar/borrar/añadir .jar), actualizaciones (Paper, Geyser, Floodgate, Via*, Java) y buscador de Modrinth. |
| **Más** | Editor de `server.properties` con presets para teléfono, mundos y respaldos (importar/exportar .zip), explorador y editor de archivos, prueba de conexión Java/Bedrock, ajustes, ayuda. |

### Actualizaciones automáticas
- Cada 6 horas (aunque la app esté cerrada) revisa Paper (Fill API v3), Geyser/Floodgate (API de GeyserMC), plugins de Modrinth y Java.
- Si el servidor está apagado se instalan al momento; si está encendido se guardan y **se aplican al siguiente arranque**.
- Avisa cuando sale una versión nueva de Minecraft y hace respaldo de los mundos antes de convertirlos.

### Si el encendido se corta mientras se crea el mundo
Paper guarda una ficha por dimensión (`world_gen_settings.dat`). Si el teléfono cierra el servidor en ese momento, el mundo queda a medias y después falla con `Encountered an unexpected exception`. `WorldGuard` (Android y iPhone) lo repara solo: si nadie había jugado, lo crea otra vez y conserva los terrenos instalados; si ya habían jugado, solo repone lo que falta y nunca reemplaza el mundo. `mundo-test.yml` prueba esos cortes con Paper.

### El servidor hace cosas solo
Ajustes → *Automático*: saludo y regalo al entrar, limpieza del suelo, guardado, reinicio programado, anuncios y comandos al encender o al entrar alguien. También hay *Nombre e icono*, *Ajuste fino* (distancias y mobs) y *Opciones de Bedrock*.

### Control a distancia
Deja el servidor en casa y manéjalo desde donde estés, con cualquier aparato que tenga CubeHost: Android → iPhone, iPhone → Android o entre iguales.
- **En el que se queda:** *Control a distancia* → *Agregar aparato* muestra un QR. **En el que te llevas:** *Controlar otro* → leer el QR o pegar el código.
- Sirve también con el servidor apagado (se enciende de lejos). Inicio, Consola, Jugadores, Forja, Mundo, Reglas, Arena y Chat trabajan con el otro aparato, y se pueden hacer respaldos. Lo que usa archivos (plugins, mundos, texturas) se hace en el aparato que los tiene.
- Cada aparato tiene su propio código, con permiso de controlar o solo de ver, y se puede quitar cuando quieras.
- **Cómo funciona:** los dos se conectan hacia afuera a un relevo MQTT (`broker.emqx.io` y `broker.hivemq.com`, los dos a la vez), así que no hay que abrir puertos ni importa el CG-NAT. Todo va cifrado de punta a punta con AES-256-GCM; la clave de 256 bits solo está en el QR. El relevo ve bytes sin sentido, y una orden copiada no se puede repetir. Son servidores públicos gratuitos, sin garantía: en *Más opciones* se puede poner un relevo propio (`mqtts://usuario:clave@servidor:8883`).
- El mismo idioma está en tres lugares: `app/…/remote/Relay.kt` y `Remote.kt`, `ios/CubeHost/Relay.swift` y `Far.swift`, y `.github/test/control.py` (el que lo prueba).

### Horario, visitas y chat
*Ajustes → Horario* enciende y apaga el servidor solo, por días. *Visitas* guarda quién entró, cuándo y cuánto jugó. *Chat* muestra lo que escriben en el juego y deja contestar como el servidor.

### Bedrock 26.60+ y NetherNet
Desde Bedrock 26.60 los jugadores entran solo por **NetherNet (WebRTC)**. Geyser necesita la librería nativa
`libdatachannel-java`, que no existe para Android, por eso salía `NetherNet will not start! Cannot identify the JVM's libc`.

- El flujo **Natives WebRTC para Bedrock** (`.github/workflows/natives.yml`) la compila para Android con la misma versión que usa Geyser, todos los días, y la publica en el release `natives`.
- La app la descarga sola y se la pasa a Geyser con `-Dlibdatachannel.native.datachannel-java.path=…`.
- Más → **Diagnóstico** revisa todo y lo arregla con un botón.

### Formas de jugar
**En casa:** 1. Misma red Wi-Fi · 2. Zona Wi-Fi del teléfono · 3. En el mismo teléfono (127.0.0.1) · 4. Cable USB/Ethernet ·
5. Nombre fijo en casa (DuckDNS) · 6. Consolas (pestaña Amigos o BedrockConnect).
**Fuera:** 7. Modo en línea de Geyser, con botón para **cambiar la dirección** y **Aceptar** para fijarla
(la app guarda la identidad de `plugins/Geyser-Spigot/nethernet` y la restaura en cada arranque) ·
8. Pestaña Amigos con MCXboxBroadcast (experimental) · 9. VPN (Tailscale, ZeroTier, NetBird) · 10. Proton VPN con puerto ·
11. Abrir puertos: con un interruptor CubeHost se lo pide solo al módem (UPnP, `tools/Upnp.kt`) y pone la dirección de internet en `bedrock.signaling.advertise-addresses` de Geyser; avisa si la compañía usa CG-NAT · 12. Túnel playit.gg (Java). Además: compartir dirección por mensaje o **código QR**.

### Convertidor Java ⇄ Bedrock
Más → **Convertidor** usa [Chunker](https://github.com/HiveGamesOSS/Chunker) (MIT) con el Java de la app. Convierte el mundo
del servidor o un `.mcworld`/`.zip`, a la versión que elijas (para Java, por defecto la misma del servidor o la más nueva que no la pase),
siempre sobre una copia. El resultado se guarda como `.mcworld` / `.zip` o se pone como mundo del servidor (con respaldo antes).
La app no deja poner en el servidor un mundo más nuevo que él: Paper lo regeneraría entero. También muestra dónde estaba el
jugador en Bedrock para llevar a todos ahí. El flujo `natives.yml` publica `chunker-cli.jar` en el release `natives`.

El flujo **Prueba del convertidor** (`convert-test.yml`) baja el Paper más nuevo, convierte un mundo real de Bedrock con Chunker,
lo abre en Paper y compara los bloques antes y después. También prueba los comandos de la Forja y la Arena PvP en esa versión.

### Comandos, mundo y jugadores
- **Comandos:** barra para escribir cualquier comando con respuesta del servidor, historial y una lista de ~130 comandos por categorías con formularios.
- **Control del mundo:** hora, clima, dificultad, reglas rápidas, velocidad del juego (`tick`), borde, limpieza.
- **Jugadores:** modo, efectos, teletransporte, kits, experiencia, encantar, tamaño, congelar, rayos, skins, admin, ban/kick con motivo.
- **Skins:** "Arreglar skins" instala y configura Bedrock Skin Restorer (y SkinsRestorer si quieres); "Recargar skin" por jugador y para todos;
  skin de una cuenta de Java o de una imagen. Las skins del Creador de personajes de Bedrock casi nunca se pueden pasar a servidores.
- **Forja:** objetos con encantamientos hasta 255 (el tope de Minecraft), varios a la vez, poderes (daño, vida, armadura, velocidad…),
  nombre de color, irrompible, pociones a medida; kits listos (Dios roto, Arquero, Maza, Palo de un golpe…) y kits propios; efectos.
- **Arena PvP:** ronda rápida con kit y cuenta 3-2-1, marcador de bajas/muertes, vida bajo el nombre, equipos rojo/azul, borde de arena, reglas,
  frases propias (título, subtítulo, barra o chat), textos de inicio y fin, y mensajes automáticos.

### Skins con accesorios (CubeHost Skins)
La carpeta `geyser-extension/` es una extensión de Geyser que la app instala sola. Al entrar un jugador de Bedrock guarda la skin
que mandó su juego (incluidas las del Creador de personajes con piezas, colores y animaciones) y se la reenvía tal cual a los demás
jugadores de Bedrock, como hace un servidor de Bedrock. También guarda una vista previa en `extensions/cubehostskins/skins/` que la
app muestra junto a la skin que tiene en Java. Modos: `all`, `persona` u `off` (Jugadores → Arreglar skins).
El flujo **Prueba de CubeHost Skins** comprueba que la extensión carga en el Geyser y el Paper más nuevos.

### Webs y contenido
- **Webs:** Chunkbase con la semilla ya puesta (mapa, slimes, fortalezas), mapa en vivo (squaremap), Modrinth, Planet Minecraft,
  MCPEDL, skins y generadores de comandos. Se pueden agregar webs propias con `{seed}`, `{ip}`, `{port}`, `{version}` y `{world}`.
- **Navegador:** lo que se descarga se reconoce y se instala donde va (plugin, mundo de Java o Bedrock, datapack, texturas `.mcpack`,
  `.mcaddon` → solo texturas).
- **Terrenos:** Terralith, Tectonic, Incendium, Nullscape y estructuras (datapacks de Modrinth) con un toque, búsqueda de más,
  varios mundos y "mundo nuevo con estos terrenos".
- **Texturas de Bedrock:** paquetes que Geyser manda a los jugadores de Bedrock.

### Segundo plano y actualizaciones
Las descargas e instalaciones siguen aunque cierres la app (servicio con notificación de progreso). La app revisa los releases de
este repositorio y baja la nueva versión con el administrador de descargas de Android.

### Protección y administración
Más → Protección instala y maneja CoreProtect (historial y deshacer), GriefPrevention (terrenos), EssentialsX (volar, modo dios,
silenciar, ocultar), OpenInv, Grim (anti-trampas), AuthMe (contraseñas) y LuckPerms. La ficha de cada jugador está por pestañas
(Rápido, Mover, Objetos, Control, Diversión, Skin y admin), muestra vida, comida, nivel y posición, y deja ver su inventario.

### Mundos, reglas y control del mundo
Varios mundos con "Jugar en este", agregar desde .zip, copiar y renombrar; respaldos con nombre, automáticos y límite; fechas en
12 horas. Las 59 reglas del juego con estilos de una sola vez. Control del mundo con la hora real del mundo, clima por tiempo y
búsqueda de aldeas, fortalezas, biomas y más.

### Energía, RAM y calor
Más → Ajustes → **Energía y RAM**. `core/Device.kt` clasifica el teléfono (entrada, media, alta) y `server/Tuning.kt` ajusta antes de encender:
- **RAM automática** según el teléfono (640 MB en uno de 2 GB, 3 GB en uno de 8 GB).
- **Java ligero** en gama de entrada (SerialGC, solo C1); en los demás G1 con encabezados compactos que devuelve a Android la memoria que no usa.
- **Modos** Fresco, Equilibrado y Máximo: núcleos, distancia de visión, límites de mobs y rangos de activación (`bukkit.yml`, `spigot.yml`).
- **Calor:** a 45 °C baja a 14 ticks y a 41 °C regresa a 20. Opcional: pausar el mundo cuando no hay nadie (`pause-when-empty-seconds`).
- **Vigilante de encendido:** si se atora, cierra Java y reintenta una vez con 128 MB menos; si Android lo mata, la próxima vez pide menos RAM.
- Antes de encender pregunta a Java qué opciones `-XX` tiene y quita las que no conoce (por ejemplo las de G1 en 32 bits).

### Plugins con piezas nativas en Android
CoreProtect 25 usa DuckDB por defecto y no trae librería para Android. `AndroidFixes` pone `database-type: sqlite` antes de encender y agrega
un `uname` que contesta "Android" para que los plugins elijan sus librerías correctas.

### Otras novedades
Play Protect: la app muestra el SHA-256 de su APK
y el formulario de Google, y el flujo de compilación lo publica en el resumen. Tema claro/oscuro/sistema, avisos en Inicio (batería, restricciones, red, temperatura, espacio), estado de la batería que se actualiza al volver a la app, reglas del juego, respaldos automáticos.

### Qué hace la app para que Bedrock conecte
- Mantiene un **MulticastLock** y **WifiLock** para que el Wi-Fi no descarte los paquetes UDP de Bedrock con la pantalla apagada.
- Ajusta Geyser solo: `auth-type: floodgate`, puerto Bedrock y `command-suggestions: false`.
- Desactiva `enforce-secure-profile` para que Bedrock pueda chatear.
- Incluye una prueba de conexión real (ping de Java por TCP y de Bedrock por UDP/RakNet).

---

## CubeHost para iPhone
Carpeta `ios/`. App nativa (iOS 15 o superior) con pestañas Servidor, Consola, Jugadores, Herramientas y Ajustes.

| iPhone | Qué se puede hacer |
|---|---|
| **Con jailbreak o TrollStore** | Todo: el servidor corre en el iPhone, plugins, varios mundos, respaldos, convertidor Java ⇄ Bedrock, skins con accesorios, terrenos, texturas, webs, diagnóstico, archivos y propiedades, más lo de abajo. |
| **Sin jailbreak** | Control a distancia de otro CubeHost, o por RCON de cualquier servidor en la misma red: jugadores, mundo, reglas, Forja, arena, protección y comandos. |

- **Por qué pide jailbreak:** iOS no deja que una app abra otro proceso ni que Java cree código mientras corre. `ios/permisos.plist` pide salir del sandbox, y `ios/helper/main.c` (`cubejava`) abre Java como proceso aparte, activa el permiso de crear código y le da al servidor la prioridad y la memoria que necesita (desde iOS 16 la escala de prioridades va de 10 en 10: un valor viejo lo dejaba como el primero que iOS cierra). La app lo comprueba de verdad antes de desbloquear el servidor (`Unlock.swift`).
- **Cómo instalar:** con TrollStore, o con AppSync Unified desde Filza o Sileo. Si se vuelve a firmar con Sideloadly, AltStore o SideStore se pierden esos permisos y queda solo el control remoto.
- **Java:** viene dentro del IPA (OpenJDK 25 para iOS de [Angel Aura](https://github.com/AngelAuraMC/angelauramc-openjdk-build), GPLv2 con Classpath Exception).
- **Si iOS cierra el servidor (código 137):** la app lee el informe que deja iOS (`JetsamEvent` o `cubejava-*.ips`), dice la causa en Problemas y reintenta con menos RAM.
- **Jugar con amigos de otros lugares:** desde Servidor, Herramientas o Ajustes (`Join.swift`). Modo en línea de Geyser, puerto del módem por UPnP (`Upnp.swift`), pestaña Amigos con MCXboxBroadcast y VPN, con QR y botón para enviar la dirección.
- **QR propio (`QR.swift`):** se dibuja sin CoreImage, que puede cerrar una app fuera del sandbox. Si la app se cierra sola, `AppCrash` guarda la causa y la pone en el informe.
- **Control en la misma red:** *Control a distancia* → *Control en la misma red* activa RCON y muestra dirección, puerto y contraseña. La conexión no va cifrada: solo en tu red o por VPN.
- **Segundo plano:** mientras el servidor está encendido la app reproduce silencio para que iOS no la duerma (Ajustes → *Seguir en segundo plano*).
- **Contenido compartido:** `ios/tools/datos.py` saca objetos, kits, comandos, reglas y fallos explicados del código de Android y los guarda en `ios/CubeHost/Resources/datos.json`.

---

## Cómo funciona Java dentro de la app
- Descarga **OpenJDK compilado para Android** del repositorio oficial de Termux (`openjdk-25`, `openjdk-21` u `openjdk-17`) con todas sus dependencias, y lo instala en la carpeta privada de la app.
- **Teléfonos de 32 bits:** el Java 25 de Termux para ARM de 32 bits tiene dos fallos que no dejan encender Paper: un bucle infinito al anotar excepciones (`DataLayout` mal alineado) y `Math.abs`, `sqrt`, `sin`… con resultados basura en el intérprete (ABI softfp). `java32.yml` compila el mismo paquete con el arreglo de `.github/java32/` y lo guarda en el release `natives`; la app lo usa sola y cambia el que ya estuviera instalado.
- Genera un almacén de certificados con los certificados de Android para que Paper pueda descargar archivos de Mojang por HTTPS.
- La app usa `targetSdk 28` (igual que Termux), porque Android solo permite ejecutar programas desde la carpeta de la app con ese target. Por eso se distribuye como APK y no en Play Store. Si eso falla, intenta lanzar Java con `/system/bin/linker64`.

---

## Compilar
El APK se compila solo con **GitHub Actions** en cada push a `main`:

1. Ve a la pestaña **Actions** del repo → *Compilar APK* → el último run.
2. Descarga el artefacto **CubeHost-apk**.
3. Para publicar una versión: crea un tag `v1.1.0` y el APK aparece en *Releases*.

Localmente: `./gradlew assembleRelease` (necesitas JDK 17 y el Android SDK).

### Firma
El repo trae `keystore/cubehost.jks` para que las actualizaciones se instalen encima sin desinstalar.
Si quieres tu propia llave privada, agrega estos *secrets* en GitHub: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

---

## Pruebas en GitHub Actions
- **Prueba en emulador** (`ui-test.yml`): instala el APK en un Android de verdad, enciende el servidor, entra a todas las pantallas y guarda capturas. También lo prueba con 2 GB de RAM.
- **Prueba en 32 bits** (`arm32-test.yml`): enciende Paper y Geyser en un Termux de 32 bits de verdad y compara las matemáticas con un Java sano.
- **Compilar IPA** (`ios.yml`): compila la app de iPhone, arma el IPA y lo prueba en un simulador, con el servidor encendido.
- **Prueba de protección y memoria** (`server-test.yml`): manda los comandos de CoreProtect y mide memoria y tiempo de encendido.

## Requisitos
- iPhone: iOS 15 o superior; para el servidor, jailbreak o TrollStore y 3 GB de RAM o más.
- Android 8.0 o superior. Ideal: ARM64 y 6 GB de RAM o más. Con 2 GB funciona en modo Fresco para pocos jugadores.
- Internet para la primera instalación (unos 150–250 MB).

## Problemas comunes
- **Código 137 / 9**: Android cerró el proceso. Quita la optimización de batería y en Android 12+ desactiva las restricciones de procesos secundarios (en Opciones de desarrollador o con
  `adb shell settings put global settings_enable_monitor_phantom_procs false`).
- **Bedrock no entra**: mismo Wi-Fi, agregar el servidor a mano con IP y puerto 19132, y Geyser actualizado.

---

Iconos del juego: [Material Design Icons](https://pictogrammers.com/library/mdi/) (Apache 2.0).

No es un producto oficial de Minecraft. No está aprobado ni asociado con Mojang o Microsoft.
