CubeHost 1.1.0

**Nuevo en 1.1.0**
- **Control a distancia:** deja el servidor en casa y contrólalo desde cualquier lugar con otro Android o un iPhone. Se empareja con un QR, va cifrado y no hay que abrir puertos. Enciende, apaga, reinicia, consola, jugadores, comandos y respaldos.
- **Jugar con amigos de otros lugares, ahora también en iPhone:** modo en línea (te da una dirección para compartir), abrir el puerto del módem, pestaña Amigos y VPN gratis, con QR y botón para enviar la dirección.
- **Abrir el puerto del módem con un interruptor** (UPnP), en Android y iPhone, sin entrar a su configuración. Avisa si tu compañía de internet no lo permite.
- La dirección en línea sale separada en **dirección** y **puerto**, como la pide Minecraft.
- **Horario:** el servidor se enciende y se apaga solo, los días que elijas. En Android también puede volver solo al prender el teléfono.
- **Chat** para leer y escribir a los que juegan, y **Visitas** con quién entró y cuánto ha jugado.
- **iPhone:** se corrigió por qué iOS cerraba el servidor al encender (código 137). Si vuelve a pasar, la app dice la causa que dejó iOS y reintenta con menos RAM.
- **iPhone:** el QR para emparejar ya no usa las piezas de iOS que podían cerrar la app con el servidor encendido. Si la app se cierra sola, el informe dice por qué.
- Si una página de descargas falla un rato (como la de Geyser), las apps insisten y avisan que no es tu internet.
- **Minecraft 26.3:** las apps vuelven a notar quién entra y sale (cambió la forma en que Minecraft lo escribe), y la lista blanca ya no queda encendida de fábrica, que no dejaba entrar a nadie en servidores nuevos.
- Ya no se esperan 30 segundos cuando Paper acomoda las carpetas del mundo.

**Lo que ya traía la 1.0.0**
- **Automático:** el servidor saluda, da un regalo la primera vez, limpia el suelo, guarda, manda anuncios y se reinicia solo cuando tú digas.
- **Nombre e icono** con colores, **Ajuste fino** de distancias y mobs, y **Opciones de Bedrock** (coordenadas, logros, gestos, texturas).
- **Compartir informe:** un archivo con todo lo necesario para encontrar una falla.
- **Mundos nuevos** de tipo plano, amplificado o de biomas grandes.
- **Teléfonos de 32 bits (como muchos de 2 GB):** ya encienden. El Java para esos teléfonos traía dos fallos; la app lo cambia sola por uno corregido la primera vez que enciendes (unos 110 MB).
- **CubeHost para iPhone:** app nativa en un IPA. Con jailbreak o TrollStore corre el servidor, con convertidor, skins, terrenos, texturas, webs y varios mundos; sin eso, controla uno que esté en otro teléfono.

**Arreglos**
- Si el teléfono cierra el servidor mientras se crea el mundo, la app lo repara sola. Antes ya no volvía a encender.
- "Atrás" regresa a donde estabas (Inicio, Jugadores, la ficha de alguien…) y ya no te manda a Más.
- CoreProtect funciona en Android: usaba una base de datos (DuckDB) que no existe para teléfonos. Ahora usa SQLite.
- Protección: puedes elegir jugadores aunque no estén conectados, y las respuestas salen en español ahí mismo.
- El servidor ya no se queda en "Iniciando…" para siempre: muestra qué está haciendo, y si se atora reintenta una vez con menos memoria.

**Menos RAM, batería y calor**
- Modos de energía: Automático, Fresco, Equilibrado y Máximo.
- La app elige la RAM según el teléfono (también en los de 2 GB o 32 bits) y le devuelve a Android la que no usa.
- Baja el ritmo si el teléfono se calienta. Opcional: pausar el mundo cuando no hay nadie.
- Permiso de batería directo, sin entrar a Ajustes.

**Diseño**
- Botones en cuadrícula con iconos propios, sin emojis.
- La Forja, los kits, los lugares y los jugadores se eligen en ventanas con buscador.
- Ficha de jugador a pantalla completa, Ajustes por secciones y menú Más por grupos.
- Consola con números de línea, filtros y pestaña Problemas: explica cada error, en qué línea está y cómo se arregla.

Para instalar: descarga el APK de abajo y ábrelo. Se instala encima de la versión anterior sin borrar tus mundos.
