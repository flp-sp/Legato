package dev.legato.desktop.core

/**
 * Configuração fixa de descoberta do servidor Legato (MVP).
 * Mesma lógica do cliente Android: hosts fixos + porta fixa.
 */
object ServerConfig {
    const val SERVER_PORT: Int = 4747

    val SERVER_HOSTS: List<String> = listOf(
        "flp-homelab.local",
        "flp-homelab" // Tailscale
    )

    fun baseUrls(): List<String> = SERVER_HOSTS.map { host ->
        "http://$host:$SERVER_PORT"
    }
}
