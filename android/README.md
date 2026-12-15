# Legato Android (MVP)

Cliente Android do Legato (Kotlin + Jetpack Compose).

## Estado

Etapa 2/3/4 (base MVP) criada:

- Projeto Gradle/Compose (esqueleto)
- Room local (`playlists`, `tracks`, `sync_state`) para espelho/estado local
- Descoberta de servidor por health check (`flp-homelab.local` / `flp-homelab`)
- Leitura de manifesto (`/manifest`)
- Fluxo de "cliente desatualizado" + pergunta de sync **1x por inicialização**
- Sync confirmada: aplica manifesto, baixa músicas novas/alteradas, remove locais deletadas no servidor
- Progresso básico de sincronização na UI
- Player local (somente arquivos baixados) com fila, play/pause, próxima/anterior, seek, loop
- Reprodução em background via Media3 `MediaSessionService` (notificação/controles externos/Bluetooth)
- Filtro por playlist na biblioteca local
- Upload de música pelo app (seleção de playlist, padrão Geral)

> Não validado por build aqui (ambiente sem Android SDK/Gradle wrapper completo). Abrir no Android Studio para sincronizar e compilar.

## Configuração fixa (MVP)

Definida em `app/src/main/java/dev/legato/app/core/ServerConfig.kt`:

- Hosts: `flp-homelab.local` e `flp-homelab` (Tailscale)
- Porta: `4747` (mesma do servidor)

## Regras importantes

- Sem streaming: tocar apenas músicas baixadas localmente.
- Perguntar sobre sincronização uma vez por inicialização quando houver conexão com o servidor.
- Reprodução deve funcionar com tela desligada/app minimizado (MediaSession).
