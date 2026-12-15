# ESPECIFICAÇÃO — Upload de músicas

- **Nome:** Upload de músicas
- **Descrição:** Define como o cliente envia músicas para o servidor do Legato.
- **Status:** Em definição (MVP)

## Objetivo

Permitir que o usuário adicione músicas à biblioteca pessoal no servidor, com metadados básicos e associação a playlist.

## Fluxo geral (MVP)

1. Usuário escolhe um ou mais arquivos de áudio no cliente.
2. Cliente seleciona a playlist de destino (padrão: **Geral**).
3. Cliente envia o arquivo para o servidor via HTTP.
4. Servidor valida o arquivo, extrai metadados das tags, registra no DB e armazena o arquivo.
5. Servidor retorna o resultado (sucesso/erro) e o item passa a constar no manifesto de sync.

> O botão de adicionar músicas aparece desabilitado até que o servidor seja descoberto **e** uma sincronização seja confirmada nesta abertura do app (ver `gestao_musicas.md`).

## Regras de negócio

- Upload é feito para o servidor pessoal do Legato (LAN/Tailscale).
- Playlist padrão: **Geral** (caso o usuário não escolha outra).
- O cliente deve mostrar progresso de upload.
- Em caso de falha, o erro deve ser claro e o usuário pode tentar novamente.

## Validações do servidor

- Aceitar apenas formatos de áudio suportados no MVP (lista definida no código; sugestão inicial: `mp3`, `flac`, `m4a`, `ogg`, `opus`, `wav`).
- Validar tamanho/limite configurado (se houver).
- Validar que o payload é um arquivo de áudio válido.
- Rejeitar requisição inválida com mensagem de erro objetiva.

## Metadados no upload

- O servidor extrai metadados das tags do arquivo no momento do upload/processamento.
- Se não houver tags suficientes, aplicar fallback (ex.: título = nome do arquivo).
- O cliente pode exibir prévia local antes do envio, mas os metadados canônicos do MVP são os persistidos pelo servidor.

## Armazenamento e deduplicação

- O servidor armazena o arquivo em storage gerenciado.
- O registro da música no DB é a fonte da verdade.
- Recomenda-se deduplicação por hash do conteúdo:
  - se o mesmo arquivo já existir, evitar duplicar armazenamento;
  - comportamento final (reutilizar registro / bloquear / perguntar) deve ser definido na implementação, mas sem corromper a biblioteca.

## API (diretrizes para implementação)

- Endpoint de upload autenticado/restrito ao ambiente privado (MVP: rede privada confiável; sem exposição pública).
- Resposta deve incluir identificador da música e status do processamento.
- Erros devem usar códigos HTTP adequados (ex.: formato inválido, arquivo grande demais, falha interna).

## Fora do MVP (roadmap)

- Upload retomável (chunked/resumable) para arquivos grandes.
- Upload em lote com relatório detalhado por arquivo.
- Enriquecimento externo de metadados no fluxo de upload.

## Critérios de aceite (MVP)

- Usuário consegue enviar uma música e ela aparece no manifesto do servidor.
- Upload sem playlist explícita vai para **Geral**.
- Arquivo com tags tem metadados preenchidos no servidor.
- Formato não suportado é rejeitado com erro claro.
- Falha de rede não gera registro inconsistente (ou gera estado claramente recuperável).
- Botão de adicionar músicas desabilitado sem servidor descoberto e sync confirmada nesta abertura.
