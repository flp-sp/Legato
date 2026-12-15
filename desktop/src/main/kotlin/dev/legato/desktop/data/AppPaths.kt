package dev.legato.desktop.data

import java.io.File

object AppPaths {
    private fun baseDir(): File {
        val os = System.getProperty("os.name").lowercase()
        val dir = when {
            os.contains("win") -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                if (appData != null) File(appData, "Legato") else File(System.getProperty("user.home"), ".legato")
            }
            os.contains("mac") -> File(System.getProperty("user.home"), "Library/Application Support/Legato")
            else -> {
                val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                if (xdg != null) File(xdg, "legato") else File(System.getProperty("user.home"), ".local/share/legato")
            }
        }
        dir.mkdirs()
        return dir
    }

    fun dbFile(): File = File(baseDir(), "legato.db")
    fun musicDir(): File = File(baseDir(), "music").also { it.mkdirs() }
}
