# ESPECIFICAÇÃO — Gerenciamento de músicas no cliente

- **Nome:** Gerenciamento de músicas no cliente
- **Descrição:** Define como o usuário apaga músicas e altera a playlist de uma música no Android, aplicando a mudança no servidor e sincronizando em seguida.
- **Status:** Em definição (MVP)
- **Plataforma alvo (MVP):** Android (Kotlin + Jetpack Compose)

## Objetivo

Permitir gerenciar a biblioteca a partir do cliente: apagar uma música e mover uma música entre playlists, com o servidor como fonte da verdade e o cliente refletindo o resultado na sincronização seguinte.

## Princípios

- O DB do servidor continua sendo a fonte da verdade para música e vínculo música-playlist.
- A edição é **por música, uma por vez**. Não há seleção múltipla no MVP.
- Nenhuma ação de gerenciamento é enviada sem conexão com o servidor.
- A alteração no servidor é **atômica**: em caso de falha, nenhuma mudança é persistida (inclusive uma playlist nova que entraria na mesma operação).
- O cliente **não toca streaming**; após apagar, a música some do dispositivo na sincronização.
- A playlist **Geral** não é excluída nem renomeada por este fluxo.

## Disponibilidade dos controles

Os botões de adicionar músicas (upload) e de configurações de cada música aparecem **desabilitados** quando não há acesso. Eles só são habilitados quando:

1. o servidor foi descoberto pelo `/health`; **e**
2. o usuário confirmou uma sincronização **nesta abertura do app**.

Se houver diferenças e o usuário recusar a pergunta de sincronização da inicialização, os controles permanecem desabilitados até que ele confirme uma sincronização manualmente. Quando a verificação não encontra diferenças, não há nada a confirmar e os controles são liberados com o servidor descoberto. A confirmação feita no fluxo de Salvar/Deletar também habilita os controles.

## Fluxo na interface

### Menu de configurações da música

Cada música da tela de playlist tem um botão que abre um menu com duas ações:

- **Deletar**
- **Mudar playlist**

Fechar ou cancelar esse menu não altera nada.

### Deletar

1. Um clique em **Deletar** abre um diálogo de confirmação de exclusão.
2. Ao confirmar, a exclusão é executada **na hora**:
   - remove o registro da música e o arquivo físico no servidor;
   - roda uma **sincronização completa** logo em seguida;
   - não abre a pergunta padrão de sincronização.
3. Cancelar o diálogo não altera nada.

### Mudar playlist

1. Um clique em **Mudar playlist** abre um menu com:
   - as playlists existentes no servidor;
   - a opção **Criar nova playlist…**.
2. A escolha fica como **rascunho local** até o usuário apertar **Salvar**.
3. **Cancelar** ou fechar o menu descarta o rascunho **sem perguntar**.
4. **Salvar**:
   - envia a alteração ao servidor (criando a playlist nova quando for o caso);
   - roda uma **sincronização completa** em seguida;
   - não abre a pergunta padrão de sincronização.

### Erros

- Se a conexão cair depois que o menu foi aberto, o app ainda tenta salvar; se a operação falhar, mostra o erro.
- Se a operação no servidor falhar, **nada é alterado** no servidor nem no cliente (transação revertida, incluindo playlist nova).
- Se a operação no servidor concluir mas a sincronização falhar, o app avisa que a alteração foi salva no servidor e que a sincronização não terminou.
- O progresso da sincronização é exibido como no fluxo normal de sync.

## Regras de sincronização

A sincronização disparada pelo gerenciamento é uma sync completa: busca um manifesto **fresco**, compara com o estado local, remove músicas deletadas, atualiza metadados/playlists e baixa arquivos faltantes. O diff antigo da inicialização não é reaproveitado.

- Se a música apagada estiver **tocando**, o player avança para a próxima música da fila. Se não houver próxima, a reprodução para e a fila é limpa.
- Se a música apagada estiver na fila mas não for a atual, ela é apenas removida da fila, sem interromper a reprodução.
- A biblioteca exibida passa a refletir o estado sincronizado.

## API (contrato MVP)

### `POST /tracks/changes`

Aplica uma alteração por requisição, em transação no banco do servidor.

Corpo JSON:

```json
{
  "track_id": "abc123",
  "operation": "delete",
  "playlist": { "id": 2 }
}
```

- `track_id`: obrigatório.
- `operation`: `delete` ou `move`.
- `playlist`: obrigatório apenas para `move`; pode vir com `id` ou `name`.
  - Se `id` for informado (maior que zero), ele tem precedência e a playlist deve existir.
  - Se vier apenas `name`, a playlist é resolvida pela normalização de nome; se não existir, é criada na mesma transação.

Resposta de sucesso (HTTP 200):

```json
{
  "status": "ok",
  "operation": "move",
  "track_id": "abc123",
  "playlist": { "id": 2, "name": "Clássicas" }
}
```

Para `delete`, a resposta não inclui `playlist`. Se o registro for removido mas o arquivo físico não puder ser apagado, a resposta inclui `warning` com o motivo.

Erros:

- `400`: payload inválido, `track_id` vazio, operação desconhecida ou `move` sem playlist.
- `404`: música ou playlist informada não encontrada.
- `500`: falha interna; nenhuma alteração é persistida.

A remoção do registro e a criação/atribuição da playlist acontecem no mesmo commit. O arquivo físico é removido depois do commit; um error nele é reportado no `warning` sem desfazer a exclusão do registro.

## Fora do MVP

- Seleção múltipla de músicas.
- Excluir ou renomear playlists.
- Editar metadados pelo cliente.
- Desfazer (undo) uma exclusão.

## Critérios de aceite (MVP)

- Sem servidor descoberto ou sem sync confirmada na abertura, os botões de upload e de configuração aparecem desabilitados.
- Com servidor descoberto e sync confirmada, cada música da playlist tem um botão de configurações.
- **Deletar** abre confirmação; ao confirmar, a música some do servidor (registro e arquivo) e do cliente após a sync.
- **Mudar playlist** permite escolher uma playlist existente ou criar uma nova; o rascunho só é aplicado ao apertar **Salvar**.
- Cancelar o menu de playlist descarta a escolha sem perguntar.
- Tanto a exclusão confirmada quanto o Salvar disparam uma sincronização completa sem abrir a pergunta padrão.
- Se a operação no servidor falhar, nada muda (nem playlist nova é criada) e o erro é mostrado.
- Ao apagar a música que está tocando, o player avança para a próxima da fila.
- O servidor continua sem fazer streaming de áudio.
