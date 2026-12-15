package dev.legato.app.core

/**
 * Configuração fixa de descoberta do servidor Legato (MVP).
 *
 * O cliente tenta os hosts abaixo na ordem definida, usando a porta fixa.
 * Não expor o servidor publicamente; uso esperado em LAN/Tailscale.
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
