# AGENTS.md — Legato

Guia para agentes de código que trabalharem neste repositório.

## Objetivo do projeto

Legato é um player de música **pessoal, self-hosted e offline-first**.

- Uso pessoal (um único dono), **sem contas/multiusuário** no MVP.
- O servidor guarda a biblioteca; os clientes sincronizam e baixam músicas.
- O cliente **só toca músicas baixadas localmente**.
- **Sem streaming** de áudio pelo servidor.
- Idioma do projeto: **PT-BR** (docs, specs, comentários e comunicação no repo).

## Decisões fixas (não contrariar no MVP)

- **Mobile:** Android nativo com Kotlin + Jetpack Compose.
- **Servidor:** Go + SQLite.
- **Fonte da verdade:** DB (SQLite) no servidor para metadados/playlists/sync.
- **Sync:** ao detectar conexão com o servidor, perguntar ao usuário **uma vez por inicialização** se deseja sincronizar.
- **Descoberta:** cliente tenta `flp-homelab.local` e `flp-homelab` (Tailscale), com porta fixa definida no código.
- **Metadados:** usar apenas tags do arquivo no MVP (sem enriquecimento externo).
- **Rede:** assumir LAN/Tailscale; não projetar para exposição pública sem proteção.

## Estrutura do monorepo

```text
.
├── AGENTS.md
├── README.md
├── LICENSE
├── .gitignore
├── .github/workflows/build.yml  # CI: gera android.zip, windows.zip, linux.zip (somente clientes)
├── sdd/SPECS/              # Especificações do produto/comportamento
├── server/                 # API em Go + SQLite (MVP)
│   ├── cmd/legato-server/  # entrypoint
│   ├── internal/config/    # porta/hosts/config
│   ├── internal/httpapi/   # rotas/handlers HTTP
│   ├── internal/db/        # SQLite
│   └── Makefile
├── android/                # App Android (Kotlin + Compose, MVP)
│   └── app/src/main/java/dev/legato/app/core/ServerConfig.kt
└── desktop/                # Cliente desktop (Kotlin/JVM + Compose Desktop)
    └── src/main/kotlin/dev/legato/desktop/core/ServerConfig.kt
```

Se a estrutura mudar, atualizar este arquivo e o `README.md`.

## Especificações (fonte de comportamento)

Antes de implementar uma feature, ler a spec correspondente:

- `sdd/SPECS/1_funcionalidade_principal.md` — player, fila, background, sync do cliente.
- `sdd/SPECS/uploads.md` — upload de músicas.
- `sdd/SPECS/metadata.md` — metadados e tags.
- `sdd/SPECS/playlists.md` — regras de playlists.

Se o comportamento mudar, **atualizar a spec no mesmo trabalho**.

## Convenções de trabalho

- Mudanças pequenas e incrementais, por etapa.
- O mantenedor faz os commits: **não criar commits automaticamente** a menos que seja pedido explicitamente.
- Não reverter mudanças do usuário sem pedir.
- Preferir soluções simples (MVP) e explícitas.
- Manter nomes/termos consistentes com as specs (ex.: “Geral”, “cliente desatualizado”).
- Se precisar de uma imagem (ícone, ilustração, mockup etc.), **não gerar/inventar a imagem**: enviar ao usuário um prompt pronto para ele gerar a imagem no Gemini.

## Convenções técnicas (quando o código existir)

### Servidor (Go)
- Manter API HTTP clara e versionável.
- Usar SQLite como persistência padrão do MVP.
- Validar entradas (tipo de arquivo, playlist, IDs).
- Não implementar streaming de áudio no MVP.

### Android (Kotlin/Compose)
- Usar arquitetura compatível com reprodução em background (MediaSession/serviço de mídia).
- Garantir funcionamento com tela desligada/app minimizado.
- Biblioteca local deve refletir apenas músicas baixadas.
- Não tocar por streaming remoto.

### Desktop (Kotlin/JVM + Compose Desktop)
- Cliente desktop separado (`desktop/`), compartilhando contrato/comportamento com o Android (mesmos hosts/porta e regras de sync).
- Sem streaming: tocar apenas arquivos baixados localmente.
- Persistência local em SQLite no diretório de dados do usuário.
- Reprodução local via `ffmpeg`/`ffprobe` + JavaSound (requer `ffmpeg` instalado no sistema).
- Empacotamento via `jpackage` (Compose Desktop): `.deb` e `.rpm` no Linux; app image no Windows.

### Comandos

Servidor (`server/`):

```bash
cd server && go mod tidy   # instalar/atualizar dependências (primeira vez)
make -C server run         # executar localmente
make -C server build       # compilar binário em server/bin/
make -C server test        # testes
make -C server fmt         # formatar
make -C server vet         # análise estática básica
```

Android (`android/`):
- Base Gradle/Compose criada na Etapa 2 (validar no Android Studio/SDK local).
- Configuração fixa de descoberta: `android/app/src/main/java/dev/legato/app/core/ServerConfig.kt`.
- Pacotes principais: `core/` (config), `data/local/` (Room), `data/remote/` (API), `data/sync/` (diff/sync), `ui/` (ViewModel/telas).

Desktop (`desktop/`):

```bash
cd desktop && ./gradlew run            # executar em desenvolvimento
cd desktop && ./gradlew packageAppImage # app portátil (SO atual)
cd desktop && ./gradlew packageDeb packageRpm # Linux (deb/rpm)
```

## Segurança e privacidade

- Não expor o servidor diretamente à internet.
- Não commitar segredos, chaves, tokens ou caminhos sensíveis.
- Não adicionar telemetria/coleta externa desnecessária.
- Tratar arquivos enviados como dados não confiáveis (validar tipo/tamanho/metadados).

## O que evitar

- Não adicionar contas, login ou multiusuário no MVP.
- Não adicionar enriquecimento externo de metadados no MVP.
- Não implementar streaming de áudio.
- Não transformar a pasta do servidor na única fonte da verdade (o DB é a fonte da verdade).
- Não fazer refactors grandes fora do escopo da etapa.
- Não remover specs antigas sem substituir por documentação equivalente.
