# ESPECIFICAÇÃO — Metadados

- **Nome:** Metadados
- **Descrição:** Define como os metadados das músicas são extraídos, armazenados e sincronizados.
- **Status:** Em definição (MVP)

## Objetivo

Garantir que as músicas tenham metadados úteis (título, artista, álbum, capa etc.) usando as informações disponíveis no próprio arquivo, com comportamento consistente entre servidor e clientes.

## Princípios (MVP)

- **Fonte de metadados no MVP:** tags do próprio arquivo de áudio.
- **Sem enriquecimento externo no MVP** (sem MusicBrainz/serviços externos).
- **Fonte da verdade:** metadados canônicos ficam no DB do servidor; clientes mantêm cópia local sincronizada.
- Uso pessoal (um único dono), sincronizado entre dispositivos do mesmo dono.

## Metadados suportados (MVP)

- Título
- Artista
- Álbum
- Artista do álbum (se disponível)
- Número da faixa / total (se disponível)
- Ano/data (se disponível)
- Gênero (se disponível)
- Duração
- Capa (arte embutida), quando disponível
- Formato/codificação básica (para exibição/diagnóstico, opcional)

## Extração

- A extração de metadados acontece no **servidor** durante o upload/processamento do arquivo.
- O servidor lê as tags do arquivo e normaliza os campos para o DB.
- O cliente recebe os metadados pelo manifesto/sync e salva localmente.

## Regras de fallback

- Se o arquivo não tiver título, usar o nome do arquivo (sem extensão) como título.
- Se faltar artista/álbum/capa, exibir valor padrão no cliente (ex.: "Artista desconhecido", "Álbum desconhecido", capa padrão).
- Campos ausentes não devem bloquear o upload (desde que o arquivo seja válido).

## Edição e consistência

- No MVP, não há editor completo de metadados no cliente.
- O manifesto de sync deve incluir os metadados necessários para renderizar a biblioteca local.
- Se os metadados no servidor forem atualizados (futuro), o cliente deve refletir a mudança na próxima sync.

## Enriquecimento externo (pós-MVP / roadmap)

Funcionalidade planejada (não implementar no MVP):

- Buscar metadados/capa em fonte externa a partir das tags/assinatura do arquivo.
- Perguntar ao usuário antes de aplicar.
- Salvar a procedência/fonte da correspondência no servidor para reutilização entre dispositivos.

> Nota: esta seção é roadmap. No MVP, usar apenas tags do arquivo.

## Critérios de aceite (MVP)

- Upload de arquivo com tags preenche título/artista/álbum no DB do servidor.
- Arquivo sem tags aparece com título derivado do nome do arquivo.
- Cliente sincronizado exibe os metadados recebidos do servidor.
- Nenhuma chamada a serviço externo de metadados é necessária para o funcionamento do MVP.
