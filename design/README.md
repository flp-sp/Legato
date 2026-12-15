# Design assets

Assets gerados para o Legato (fonte). Não gerar imagens automaticamente no repo; quando precisar de novas imagens, usar prompts no Gemini.

## Arquivos

- `branding/icon.jpeg` — ícone/logo do app (fonte, 1024x1024). Usar para gerar mipmaps/adaptive icon do Android.
- `ui/placeholder-cover.jpeg` — placeholder de capa para músicas sem arte (1024x1024).
- `ui/empty-library.jpeg` — ilustração para estado vazio/biblioteca sem músicas (1200x800).

## Observação

Na integração Android, copiar os assets de UI para `android/app/src/main/res/drawable-nodpi/` quando forem usados pela interface.
