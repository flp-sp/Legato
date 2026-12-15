# ESPECIFICAÇÃO — Playlists

- **Nome:** Playlists
- **Descrição:** Define como as playlists organizam as músicas no Legato.
- **Status:** Em definição (MVP)

## Objetivo

Permitir organizar a biblioteca pessoal em playlists, com sincronização consistente entre servidor e clientes.

## Princípios

- **Fonte da verdade:** playlists e vínculo música-playlist ficam no DB do servidor.
- A organização em pastas pode ser usada como convenção de armazenamento/importação, mas não substitui o DB.
- Uso pessoal, sem compartilhamento/multiusuário no MVP.

## Regras principais

- Existe sempre uma playlist padrão chamada **Geral**.
- Músicas sem playlist explícita pertencem à **Geral**.
- Uma música pertence a pelo menos uma playlist (no MVP, **exatamente uma** playlist para simplificar).
- O nome da playlist deve ser único (comparação normalizada para evitar duplicidade acidental).

## Estrutura em pastas (referência / compatibilidade)

O projeto pode adotar organização em disco no servidor semelhante a:

```text
musicas/
  classicas/
  modernas/
  chopin/
```

Regra de mapeamento:

- A pasta de primeiro nível representa a playlist (ex.: `classicas` -> playlist "Classicas").
- Subpastas pertencem à mesma playlist da pasta raiz.
  - Ex.: `musicas/classicas/beethoven/` => músicas na playlist "Classicas".
- Arquivos soltos na raiz de `musicas/` (se esse modo existir) mapeiam para **Geral**.

> Observação: mesmo quando houver espelhamento em pastas, o vínculo canônico é o registro no DB.

## Comportamento no MVP

### Operações suportadas
- Listar playlists.
- Visualizar músicas por playlist.
- Atribuir playlist no upload (padrão: Geral).
- Criar playlist no upload ou ao mudar a playlist de uma música.
- Mover música entre playlists pelo cliente, uma música por vez (conforme `gestao_musicas.md`).

A criação e a movimentação pelo cliente só são habilitadas quando o servidor foi descoberto e uma sincronização foi confirmada nesta abertura.

### Operações desejáveis (MVP se houver tempo)
- Renomear playlist.
- Excluir playlist (exceto Geral).

### Regras para exclusão/renomeação
- A playlist **Geral** não pode ser excluída nem renomeada.
- Ao excluir uma playlist, as músicas dela devem ser movidas para **Geral** (não apagar músicas).
- Renomear playlist não deve quebrar referências locais após sync.

## Sincronização

- O manifesto de sync informa a playlist de cada música.
- Ao mover uma música, o cliente envia a alteração ao servidor e roda uma sincronização completa em seguida, refletindo a nova playlist localmente sem abrir a pergunta padrão de sync.
- A criação de playlist feita nesse fluxo é atômica com a movimentação: se a movimentação falhar, a playlist não é criada.
- Se uma playlist deixar de existir no servidor, o cliente aplica a regra canônica recebida (músicas em Geral).

## Critérios de aceite (MVP)

- A playlist **Geral** existe por padrão.
- Upload sem playlist vai para **Geral**.
- Cliente lista músicas separadas por playlist após sync.
- Subpastas (quando usadas na organização/importação) não criam playlists aninhadas; pertencem à playlist raiz.
- Nenhuma música fica “órfã” sem playlist.
- Cliente consegue mover uma música para outra playlist e criar uma playlist nova dentro desse fluxo.
- Falha ao mover/criar não deixa registro parcial no servidor.
