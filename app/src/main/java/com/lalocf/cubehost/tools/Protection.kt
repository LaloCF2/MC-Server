package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths

/** Qué plugins de protección y administración hay instalados. */
object Protection {
    private fun has(vararg prefixes: String) = AppPaths.pluginsDir.listFiles()?.any { f ->
        f.isFile && f.name.endsWith(".jar") && prefixes.any { f.name.lowercase().startsWith(it) }
    } ?: false

    val coreprotect get() = has("coreprotect")
    val griefprevention get() = has("griefprevention")
    val essentials get() = has("essentialsx", "essentials")
    val grim get() = has("grim")
    val authme get() = has("authme")
    val openinv get() = has("openinv")
    val luckperms get() = has("luckperms")

    data class Item(val id: String, val name: String, val emoji: String, val what: String, val installed: () -> Boolean)

    val ITEMS = listOf(
        Item("coreprotect", "Historial y deshacer (CoreProtect)", "🕓", "Guarda cada bloque puesto o roto y lo que se saca de los cofres. Si alguien destruye algo, se deshace con un toque.") { coreprotect },
        Item("griefprevention", "Terrenos protegidos (GriefPrevention)", "🏡", "Cada jugador protege su casa con una pala de oro, sin que tengas que hacerlo tú. También funciona en Bedrock.") { griefprevention },
        Item("essentialsx", "Comandos de admin (EssentialsX)", "🧰", "Volar, modo dios, silenciar, ocultarse, /home, /spawn, /tpa y más. Los botones salen en la ficha de cada jugador.") { essentials },
        Item("openinv", "Ver inventarios (OpenInv)", "🎒", "Abre el inventario y el cofre de ender de cualquiera aunque esté desconectado (/openinv nombre).") { openinv },
        Item("grimac", "Anti-trampas (Grim)", "🛑", "Frena hacks de vuelo, velocidad y combate de los de Java. Ya distingue a los de Bedrock para no castigarlos de más.") { grim },
        Item("authmereloaded", "Contraseña al entrar (AuthMe)", "🔑", "Indispensable si aceptas cuentas no originales (online-mode=false): así nadie entra con el nombre de un admin.") { authme },
        Item("luckperms", "Rangos y permisos (LuckPerms)", "🎖️", "Crea rangos (VIP, ayudante…) y decide qué comandos puede usar cada uno.") { luckperms },
    )
}
