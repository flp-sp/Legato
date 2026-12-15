# Legato

Player de música pessoal e self-hosted, com sincronização entre dispositivos e reprodução **offline**. Sua biblioteca fica no seu servidor, e os clientes baixam as músicas para tocar localmente.

## Visão geral

O Legato foi pensado para **uso pessoal** (um único dono, sem contas de usuário). Você sobe suas músicas para o seu servidor, e os aplicativos sincronizam a biblioteca e baixam os arquivos localmente.

Princípios do projeto:

- **Pessoal e self-hosted:** um servidor, uma biblioteca.
- **Offline-first:** o cliente só toca músicas baixadas localmente.
- **Sem streaming:** o servidor não faz streaming de áudio.
- **Sync consciente:** ao detectar conexão com o servidor, o cliente pergunta se deve sincronizar (uma vez por inicialização).
- **Privado por padrão:** pensado para rede local/Tailscale.

## Status

Em desenvolvimento inicial (MVP em planejamento/implementação).

## Stack (MVP)

- **Servidor:** Go + SQLite
- **Cliente mobile (prioridade):** Android nativo com Kotlin + Jetpack Compose
- **Cliente desktop:** Kotlin/JVM + Compose Desktop (Windows/Linux)

## Funcionalidades do MVP

- Upload de músicas para o servidor (com playlist)
- Leitura de metadados das tags do arquivo (título, artista, álbum, capa, etc.)
- Manifesto de sincronização (diff entre servidor e cliente)
- Download local das músicas no cliente
- Player offline com fila e controles básicos
- Reprodução em background no Android (tela desligada / app minimizado)
- Controles de mídia externos (ex.: Bluetooth)
- Playlists (incluindo a playlist padrão **Geral**)

Fora do MVP (roadmap): enriquecimento externo de metadados, streaming, upload retomável, web, multiusuário.

## Arquitetura (resumo)

- **Fonte da verdade:** SQLite no servidor (biblioteca, metadados, playlists, estado necessário para sync).
- **Armazenamento:** arquivos de áudio guardados pelo servidor em storage gerenciado.
- **Sync:** cliente compara manifesto local x servidor; se houver diferença, mostra aviso de cliente desatualizado e oferece sincronização.
- **Descoberta do servidor (MVP):** o cliente tenta `flp-homelab.local` e `flp-homelab` (Tailscale), usando porta fixa definida no código.

Detalhes nas specs em [`sdd/SPECS/`](./sdd/SPECS/).

## Estrutura do repositório

```text
.
├── README.md
├── AGENTS.md
├── LICENSE
├── .gitignore
├── .github/workflows/   # CI (build dos clientes)
├── sdd/
│   └── SPECS/
│       ├── 1_funcionalidade_principal.md
│       ├── metadata.md
│       ├── playlists.md
│       └── uploads.md
├── server/      # API Go + SQLite
├── android/     # cliente Android (Kotlin + Compose)
└── desktop/     # cliente desktop (Kotlin/JVM + Compose Desktop)
```

## Como executar

### Servidor (Go)

Pré-requisitos:

- Go 1.22+ instalado
- Rede local/Tailscale (não expor publicamente)

Primeira execução:

```bash
cd server
go mod tidy
go run ./cmd/legato-server
```

Ou com Makefile:

```bash
cd server
go mod tidy
make run
```

Configuração padrão (código/ambiente):

- Porta: `4747` (constante em `server/internal/config/config.go`, override com `LEGATO_PORT`)
- Bind: `0.0.0.0` (`LEGATO_HOST`)
- DB: `./data/legato.db` (`LEGATO_DB_PATH`)
- Arquivos: `./data/music/` (`LEGATO_DATA_DIR`)

Verificação rápida:

```bash
curl http://localhost:4747/health
curl http://localhost:4747/manifest
```

Upload de teste:

```bash
curl -F "file=@/caminho/para/musica.mp3" -F "playlist=Geral" http://localhost:4747/upload
```

### Android (Kotlin + Compose)

Pré-requisitos:

- Android Studio (SDK Android 35+ / JDK 17+)
- Android SDK configurado (`ANDROID_HOME` ou `android/local.properties`)
- `adb` no PATH
- Dispositivo/emulador Android (minSdk 26)

#### Opção A — Android Studio

1. Abra a pasta `android/` no Android Studio.
2. Aguarde o sync do Gradle.
3. Execute o app no dispositivo.

#### Opção B — Script (build + install via ADB)

Com o celular conectado e com depuração USB ativa:

```bash
adb devices
./scripts/build-install-android.sh
```

Se houver mais de um dispositivo, informe o serial:

```bash
./scripts/build-install-android.sh RXCW509HQWF
```

O script faz:
- build do APK debug (`./gradlew assembleDebug` em `android/`)
- instalação via `adb install -r`
- abertura do app (`dev.legato.app`)

APK gerado:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

Comportamento esperado no MVP:

- O app tenta conectar em `http://flp-homelab.local:4747` e `http://flp-homelab:4747`.
- Se encontrar o servidor e houver diferença, pergunta se deseja sincronizar (1x por inicialização).
- Apenas músicas baixadas localmente aparecem para reprodução.

### Desktop (Kotlin/JVM + Compose Desktop)

Pré-requisitos:

- JDK 17+
- O servidor Legato acessível na rede (LAN/Tailscale), como no Android

Executar em desenvolvimento:

```bash
cd desktop
./gradlew run
```

Empacotar localmente (no SO alvo):

```bash
cd desktop
./gradlew packageAppImage   # app portátil
./gradlew packageDeb        # Linux (.deb)
./gradlew packageRpm        # Linux (.rpm)
```

Observações do porte desktop (MVP):

- Mesmo comportamento de sync do Android: descobre `flp-homelab.local` / `flp-homelab:4747`, pergunta sync **1x por inicialização** quando há diferença.
- Sem streaming: só toca músicas baixadas localmente.
- Biblioteca local em SQLite no diretório de dados do usuário (ex.: `~/.local/share/legato/` no Linux, `%APPDATA%\\Legato\\` no Windows).
- Reprodução local via `ffmpeg`/`ffprobe` (precisa estar instalado no sistema).

### CI (GitHub Actions)

O workflow `.github/workflows/build.yml` compila os clientes e publica 3 artefatos (somente cliente):

- `android.zip` — APK do cliente Android
- `windows.zip` — cliente desktop Windows (app portátil)
- `linux.zip` — cliente desktop Linux (`.deb` + `.rpm`)

## Segurança

O servidor **não deve ser exposto diretamente à internet** sem proteção.

Recomendações:

- Acessar apenas por rede privada (Tailscale ou WireGuard) ou LAN confiável.
- Não publicar o serviço sem autenticação/rede privada.
- Não commitar segredos, tokens ou dados pessoais no repositório.

## Roadmap e etapas de implementação

O desenvolvimento deve ser feito em **etapas pequenas e versionadas no Git** (commits feitos pelo mantenedor).

### Etapa 0 — Base do projeto
- [x] Estrutura do monorepo (`server/`, `android/`)
- [x] Convenções de build/lint/teste
- [x] Configuração de porta/hosts do servidor no código

### Etapa 1 — Servidor MVP
- [x] Modelo de dados SQLite (músicas, playlists, metadados, arquivos)
- [x] Endpoint de health/conexão
- [x] Endpoint de manifesto de sync
- [x] Endpoint de upload
- [x] Endpoint de download de arquivo
- [x] Extração de metadados de tags no upload

### Etapa 2 — Android MVP (base)
- [x] Projeto Android + arquitetura base
- [x] Banco local (espelho do manifesto / estado local)
- [x] Descoberta de servidor (`flp-homelab.local` / `flp-homelab`)
- [x] Fluxo de “cliente desatualizado” + confirmação de sync (1x por inicialização)

### Etapa 3 — Sync e download
- [x] Comparação de manifesto (diff)
- [x] Download de músicas novas/alteradas
- [x] Remoção local de músicas deletadas no servidor (após sync confirmada)
- [x] Progresso de sincronização

### Etapa 4 — Player MVP
- [x] Biblioteca local (somente músicas baixadas)
- [x] Fila, controles básicos, timeline, loop
- [x] Reprodução em background + notificação de mídia
- [x] Controles externos/Bluetooth

### Etapa 5 — Playlists e polimento
- [x] Playlist Geral + seleção de playlist no upload
- [x] Listagem/filtragem por playlist
- [x] Ajustes de UX/erros e testes (base)

### Pós-MVP
- [ ] Upload retomável para arquivos grandes
- [ ] Enriquecimento externo de metadados (com confirmação do usuário)
- [ ] Desktop
- [ ] Web
- [ ] Melhorias de observabilidade e backup

## Licença

GPLv2. Veja [`LICENSE`](./LICENSE).
