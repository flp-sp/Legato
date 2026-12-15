# Legato Android (MVP)

Cliente Android do Legato (Kotlin + Jetpack Compose).

## Estado

Etapa 0: estrutura inicial e constantes de descoberta do servidor.
O projeto Gradle/Android Studio será criado na Etapa 2.

## Configuração fixa (MVP)

Definida em `app/src/main/java/dev/legato/app/core/ServerConfig.kt`:

- Hosts: `flp-homelab.local` e `flp-homelab` (Tailscale)
- Porta: `4747` (mesma do servidor)

## Regras importantes

- Sem streaming: tocar apenas músicas baixadas localmente.
- Perguntar sobre sincronização uma vez por inicialização quando houver conexão com o servidor.
- Reprodução deve funcionar com tela desligada/app minimizado (MediaSession).
