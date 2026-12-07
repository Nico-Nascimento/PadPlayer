# PlayerAll

App Android que toca músicas e pads (MP3 já salvos no celular) durante o louvor. É usado ao vivo:
silêncio inesperado, corte seco ou volume saltando é o pior tipo de bug.
As funções estão descritas no `README.md`; atualize-o quando mudar algo visível ao usuário.

## Compilar

Requer JDK 17 e Android SDK 34 (`local.properties` com `sdk.dir`, fora do Git).
Se `JAVA_HOME` não estiver definido, no Git Bash:

```bash
export JAVA_HOME="$(ls -d "$HOME"/.jdks/jdk-17* | head -1)"
./gradlew compileDebugKotlin   # checagem rápida
./gradlew testDebugUnitTest    # testes no PC
./gradlew assembleRelease      # mesmo alvo do GitHub Actions, com R8
```

- APK: `app/build/outputs/apk/release/app-release.apk`
- Antes de um push, rode `assembleRelease`: o R8 pode falhar onde o debug passa.
- **Push na `main` publica uma Release nova.** Só faça push quando for pedido.
- Testes automatizados: por enquanto só `PlaylistFile`. Som, fade e notificação precisam ser testados no celular.

## Arquitetura

Estado em `object`s globais que expõem `StateFlow`; a UI observa com `collectAsState()`
e chama funções deles. Não há ViewModel, injeção de dependência nem banco de dados.
`PlayerApp.kt` inicializa `Settings`, `PlaylistStore` e `PlayerEngine`, nessa ordem
(o motor lê as preferências ao iniciar).

- `PlayerEngine`: dois ExoPlayers ("decks"). `switchTo()` prepara o deck inativo em volume 0
  (`pendingSwitch`); só quando ele fica pronto `completeSwitch()` o torna ativo e cruza os fades.
  Se falhar, `onSwitchFailed()` mantém o atual. Fila e índice do `State` só mudam na troca concluída.
  `seekTo()` usa o mesmo caminho quando está tocando (mesma música no outro deck, `seekMs`), com fade curto;
  pausado, muda a posição direto no deck ativo.
- `PlayerService`: só mantém o app vivo em segundo plano e mostra a notificação.
  A lógica de reprodução fica no `PlayerEngine`.
- `Library`: consulta o MediaStore; atualiza a cada `onResume`.
- `PlaylistStore`: listas em `filesDir/playlists.json`. `PlaylistFile` lê e grava, com a versão anterior
  em `.bak`; arquivo ilegível é guardado como `.danificado-…`, nunca sobrescrito.

## Cuidados

- O foco de áudio do ExoPlayer fica desligado de propósito: ligado, um deck pausaria o outro
  no crossfade.
- Acesse os players só na thread principal.
- Mude volume por `fade()`, e chame `cancelFade()` antes de mexer direto em um deck.
  Um fade cancelado não executa o `onDone`.
- `isPlaying` é a intenção do usuário, não o estado do player: fica `false` já no início do fade-out.
- A fila é uma cópia feita em `playQueue()`: editar uma lista não altera a que está tocando.
- Ao mudar `playlists.json` ou as chaves de `Settings`, continue lendo o formato antigo
  (campos novos com `optX`). Atualizar o app não pode apagar as listas de ninguém.
- Não troque `app/debug.keystore` nem o `applicationId`: o APK novo deixaria de instalar
  por cima do anterior. O app se chamava Pad Player: por isso `com.nico.padplayer`, `pad_settings`
  (preferências) e `pad_playback` (canal da notificação) continuam com o nome antigo.
- `minSdk` é 26: proteja APIs mais novas com `Build.VERSION.SDK_INT`.

## Convenções

- Textos da interface, comentários e commits em português. Os textos ficam direto no Compose.
- Tema sempre escuro; use as cores de `MaterialTheme.colorScheme`, definidas em `ui/Theme.kt`.
- Prefira soluções simples, sem dependências novas sem necessidade: o APK tem menos de 2 MB.

## Próximos passos

Remova cada item daqui quando estiver concluído.

1. **Mais testes automatizados**: cobrir a troca de música (próxima apagada ou corrompida, toques rápidos),
   o avanço na música, as operações das listas (`PlaylistStore`) e a lógica de fade/crossfade.
2. **Baixar áudio do YouTube** (planejado, começar só quando for pedido). Usar só com conteúdo próprio,
   livre ou autorizado.
   - **Entrada**: colar o link no app ou usar "Compartilhar" no YouTube (`ACTION_SEND` de texto).
   - **Link de vídeo**: baixa só o áudio, que aparece em "Todas as músicas", sem criar lista.
   - **Link de playlist**: baixa todos os áudios e cria uma lista no app com o mesmo nome e na mesma
     ordem da playlist do YouTube.
   - **Link de vídeo aberto dentro de uma playlist** (`watch?v=…&list=…`): perguntar se baixa só o
     vídeo ou a playlist inteira.
   - **Formato**: preferir M4A (AAC), que o YouTube já costuma fornecer: sem reconversão, é mais rápido e
     não perde qualidade. Converter só quando não houver M4A. Hoje `Library.query` só acha MP3: incluir
     os M4A de `Music/PlayerAll`, sem trazer gravações de voz e áudios de outras pastas.
   - **Arquivos**: salvar em `Music/PlayerAll` pelo MediaStore (`IS_PENDING` a partir da API 29; nas
     API 26 a 28 precisa de permissão de escrita). A lista usa as URIs devolvidas pelo MediaStore.
   - **Falhas**: vídeo privado ou removido não interrompe a playlist; no fim, avisar quais faltaram e
     permitir tentar de novo. Não baixar de novo o que já está no celular (guardar o ID do vídeo).
   - **Em segundo plano**: serviço separado do `PlayerService`, com progresso ("3 de 12") e cancelar na
     notificação. O download não pode interferir na música que está tocando.
   - **Biblioteca**: youtubedl-android (yt-dlp, e FFmpeg se precisar). O APK cresce dezenas de MB; conferir
     se dá para dispensar o FFmpeg e gerar só para `arm64-v8a`. O YouTube muda com frequência: o app
     precisa atualizar o yt-dlp sozinho, sem depender de um APK novo.
   - **Ordem**: primeiro um vídeo, depois playlists e por último o "Compartilhar".
