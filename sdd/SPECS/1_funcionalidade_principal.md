# ESPECIFICAÇÃO — Player e sincronização do cliente

- **Nome:** Player e sincronização do cliente
- **Descrição:** Define o comportamento do player de música e da sincronização local no cliente.
- **Status:** Em definição (MVP)
- **Plataforma alvo (MVP):** Android (Kotlin + Jetpack Compose)

## Objetivo

Permitir que o usuário toque sua biblioteca pessoal offline no Android, com sincronização manual confirmada contra o servidor do Legato.

## Princípios

- O cliente **só toca músicas baixadas localmente**.
- O servidor **não faz streaming** de áudio.
- A biblioteca exibida no app reflete o conteúdo local baixado.
- Sync é **consciente**: o usuário decide quando sincronizar.

## Funcionalidades do player (MVP)

### Fila de reprodução
- Tocar músicas em fila.
- Avançar para a próxima música.
- Voltar para a música anterior da fila.
- Voltar para o início da música atual.
- Alterar manualmente a ordem da fila.
- Gerar fila aleatória a partir de uma playlist.

### Gerenciamento de músicas no cliente
- O cliente permite apagar uma música e mudar a playlist de uma música, conforme `gestao_musicas.md`.
- Os controles de gerenciamento e o botão de adicionar músicas só ficam habilitados quando o servidor foi descoberto **e** uma sincronização foi confirmada nesta abertura (ou quando não há nada para sincronizar).

### Controles
- Play / Pause.
- Seek por timeline (barra de progresso da música atual).
- Próxima / anterior.
- Modos de loop (3 estados):
  - Sem loop
  - Loop da playlist/fila
  - Loop da música atual

### Estado do player
- Persistir fila e posição atual localmente (para retomar após fechar o app), quando viável no MVP.
- Ao remover uma música local por sync, o player deve tratar o item indisponível com segurança (pular/atualizar fila).
- Se a música removida estiver tocando, o player avança para a próxima da fila; se não houver próxima, para e limpa a fila. Se estiver apenas na fila, é removida sem interromper a reprodução.

## Requisitos Android (obrigatórios)

- A reprodução deve continuar com:
  - tela desligada;
  - app minimizado;
  - troca de app.
- Integrar com controles de mídia do sistema (notificação de mídia / MediaSession).
- Suportar controles externos (ex.: fones Bluetooth): play/pause, próximo, anterior.
- Tratar foco de áudio (chamadas, outros apps) de forma previsível.

## Sincronização (MVP)

### Descoberta de conexão
- O cliente tenta localizar o servidor nos hosts:
  - `flp-homelab.local`
  - `flp-homelab` (Tailscale)
- A porta é fixa e definida no código (constante do app).

### Regra de confirmação
- Quando houver conexão com o servidor, o app deve perguntar ao usuário se deseja sincronizar.
- A pergunta deve acontecer **uma vez por inicialização** (o usuário decide uma vez por abertura do app).
- O usuário pode recusar; nesse caso o app segue em modo offline com os dados locais e os controles de gerenciamento/upload permanecem desabilitados nesta abertura.
- A sincronização disparada por uma ação de gerenciamento (exclusão confirmada ou **Salvar** da playlist) não abre a pergunta: a própria ação serve como confirmação nesta abertura.
- Quando a verificação não encontra diferenças, não há sincronização a confirmar e os controles de gerenciamento/upload são liberados com o servidor descoberto.

### Fluxo de sync (quando confirmada)
1. Cliente consulta o manifesto do servidor.
2. Cliente compara manifesto do servidor com o estado local.
3. Se houver diferenças, o cliente:
   - baixa músicas novas/alteradas;
   - remove localmente músicas deletadas no servidor;
   - atualiza metadados/playlists locais.
4. Exibe progresso durante a sincronização.
5. Ao final, atualiza a biblioteca local.
6. Quando a sync é disparada pelo gerenciamento de músicas, usa um manifesto fresco (não reaproveita o diff calculado na abertura).

### Cliente desatualizado
- Se o cliente detectar diferença entre local e servidor, deve mostrar aviso de **"cliente desatualizado"**.
- Enquanto não sincronizar, o app continua tocando apenas o que já está baixado.

### Primeira inicialização
- Na primeira inicialização (sem biblioteca local), ao conectar e confirmar sync, mostrar barra/progresso de sincronização inicial.

## Comportamento offline

- Sem conexão com servidor: app funciona normalmente com a biblioteca local.
- Músicas não baixadas **não aparecem** na biblioteca local.
- Não existe streaming remoto para contornar falta de download.

## Erros e estados esperados

- Servidor não encontrado.
- Servidor encontrado, mas sync recusada pelo usuário.
- Falha de rede durante download.
- Arquivo local corrompido/ausente (marcar para nova sync).
- Sem espaço de armazenamento (informar erro e manter estado consistente).

## Critérios de aceite (MVP)

- Usuário consegue tocar uma música baixada com tela desligada.
- Controles de play/pause/próximo/anterior funcionam no app e via controle externo.
- Modos de loop funcionam conforme especificado.
- Ao conectar no servidor, o app pergunta sobre sync apenas 1x por inicialização.
- Após sync confirmada, novas músicas do servidor ficam disponíveis localmente.
- Sem sync/download, músicas não baixadas não aparecem para reprodução.
- O servidor não é usado para streaming de áudio.
- Com servidor descoberto e sync confirmada, o cliente permite apagar uma música e mudar sua playlist, aplicando a mudança no servidor e sincronizando em seguida, sem nova pergunta de sync.
- Ao apagar a música que está tocando, o player avança para a próxima da fila.
