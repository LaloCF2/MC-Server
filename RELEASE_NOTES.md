CubeHost 1.0.0

**Nuevo**
- **Teléfonos de 32 bits (como muchos de 2 GB):** ya encienden. El Java para esos teléfonos traía dos fallos; la app lo cambia sola por uno corregido la primera vez que enciendes (unos 110 MB).
- **CubeHost para iPhone:** app nativa en un IPA. Con jailbreak o TrollStore corre el servidor; sin eso, controla uno que esté en otro teléfono.
- **Control desde otro aparato:** en Ajustes, para manejar este servidor desde el iPhone.

**Arreglos**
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
