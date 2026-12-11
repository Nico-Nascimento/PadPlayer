# PlayerAll

App Android que toca músicas e pads (MP3 do celular ou áudio baixado do YouTube) durante o louvor. É usado ao vivo:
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
- Testes automatizados: só `PlaylistFile`, `PlaylistRows`, `PlayOrder`, `Release`, as regras de download
  (`YoutubeLink`, `DownloadRules`), as do corte (`TrimRules`), os efeitos da faixa exportada (`SongEffects`), as do tom (`Transpose`), as da velocidade (`Tempo`)
  as das seções (`Sections`), as do click (`Metronome`, `ClickProcessor`) e as da detecção de BPM, batidas e tom
  (`analysis/`, com áudio sintético).
  Som, fade, notificação, a contagem, o download e o corte em si precisam ser testados no celular.

## Arquitetura

Estado em `object`s globais que expõem `StateFlow`; a UI observa com `collectAsState()`
e chama funções deles. Não há ViewModel, injeção de dependência nem banco de dados.
`PlayerApp.kt` inicializa `Settings`, `PlaylistStore`, `SongSettings`, `Click` e `PlayerEngine`, nessa ordem
(o motor lê as preferências ao iniciar).

- `PlayerEngine`: dois ExoPlayers ("decks"). `switchTo()` prepara o deck inativo em volume 0
  (`pendingSwitch`); só quando ele fica pronto `completeSwitch()` o torna ativo e cruza os fades.
  Se o deck inativo ainda soa (crossfade em andamento), a troca espera um fade rápido dele
  (`PendingSwitch.loaded` falso até carregar): nunca dê `stop()` num deck soando.
  Se falhar, `onSwitchFailed()` mantém o atual. Fila e índice do `State` só mudam na troca concluída.
  `seekTo()` usa o mesmo caminho quando está tocando (mesma música no outro deck, `seekMs`), com fade curto;
  pausado, muda a posição direto no deck ativo.
  A ordem de próximo/anterior (com ou sem aleatório) vem de `PlayOrder`; a fila em si nunca é embaralhada.
  Tom e velocidade (`PlaybackParameters`, regras em `Transpose` e `Tempo`) são postos no deck em `switchTo()`,
  conforme a música; `setPitch()`/`setSpeed()` mudam ao vivo só os decks com a mesma URI (no seek em crossfade, os
  dois). Posições e durações são da música; fades contam em tempo real: compare os dois com `Tempo.realMs()`/
  `mediaMs()` e `State.speed` (avanço do "seguir lista", `maxSeekMs()`, antecipação do loop, barra da notificação).
  `State.fadeOnPause`/`fadeOnSkip` desligados trocam o fade por `NO_FADE_MS` (não estala) e, no "seguir lista", a
  próxima só entra em `onActiveEnded()`. Parar e o seek não dependem deles.
  A repetição de trecho (`State.loop`) é feita no `tick()`: `LOOP_LEAD_MS` antes do fim, o mesmo caminho do seek
  volta ao início; enquanto há loop, "seguir lista" não avança. O loop sai em `seekTo()` para fora do trecho,
  ao trocar de música (troca sem `seekMs`) e ao parar.
- `SongSettings`: ajustes por música (tom, velocidade e marcadores de seção, regras em `Sections`), pela URI, em
  `SharedPreferences` `song_settings` (marcadores como JSON; ilegível vira lista vazia).
  Valem em todas as listas e na aba Músicas. As funções novas ficam na aba "Avançado" (`ui/AdvancedScreen`).
- `PlayerService`: só mantém o app vivo em segundo plano e mostra a notificação, que o Android desenha a partir
  da `MediaSession`. No Android 13+ os botões vêm do `PlaybackState`; antes, das ações da notificação: mude os dois.
  A lógica de reprodução fica no `PlayerEngine`.
- `Library`: consulta o MediaStore; atualiza a cada `onResume`. M4A só entra se estiver em `Music/PlayerAll`.
- `PlaylistStore`: listas em `filesDir/playlists.json`. `PlaylistFile` lê e grava, com a versão anterior
  em `.bak`; arquivo ilegível é guardado como `.danificado-…`, nunca sobrescrito.
- `PlaylistRows`: chave de cada linha da lista (a mesma música pode se repetir); seleção, remoção e arraste
  usam a chave, não a posição. `ui/DragReorder` só muda o que é mostrado; a ordem é gravada ao soltar.
- `ui/ShareUi`: `shareTracks()` entrega a outro app as URIs do MediaStore (o arquivo original, sem tom nem velocidade).
  Pode falhar com arquivo apagado ou músicas demais: a exceção é tratada ali.
- `download/`: `Downloader` é a fila (um por vez) e expõe o estado; `DownloadService` só mantém o app vivo
  e notifica. `YtDlp` executa o yt-dlp (Python, em outro processo) e o atualiza uma vez por dia, voltando à
  versão anterior se a nova não abrir. `AudioRemuxer` reempacota o AAC em M4A comum, no lugar do FFmpeg.
  `DownloadStore` grava em `Music/PlayerAll` e guarda, em `yt_downloads`, o que já foi baixado.
  `Covers` acha a capa da notificação: a do arquivo ou a miniatura do vídeo, guardada em `cacheDir/covers`.
- `trim/`: `Trimmer` expõe o estado do corte ou da exportação (um por vez); `AudioTrimmer` decodifica com o `MediaCodec`, corta,
  aplica os fades (`TrimRules`) e codifica de novo em AAC/M4A, em prioridade baixa. O resultado é uma música nova,
  gravada por `DownloadStore.saveAudio()`; o original nunca é alterado. `ui/TrimUi` tem a tela e um ExoPlayer
  próprio para a prévia, que só toca com o `PlayerEngine` parado.
  Exportar a faixa é o mesmo caminho sem corte (`cut` nulo) e com `SongEffects`: `ClickProcessor` (com `fixed`, sem
  seguir os ajustes ao vivo) e depois o `SonicAudioProcessor` do Media3, na mesma ordem do player. Um efeito novo
  que mude o som ao vivo entra também ali.
- `analysis/`: `Analyzer` expõe o estado da detecção de BPM e tom (uma por vez) e grava o resultado em
  `SongSettings` (`SongAnalysis`). `AudioAnalyzer` decodifica com o `MediaCodec` em mono ~11 kHz, em prioridade baixa;
  `FeatureExtractor` (curva de ataques e notas, sem guardar a música), `BpmDetector` (autocorrelação) e
  `KeyDetector` (perfis Krumhansl-Kessler) não dependem do Android. `BeatGrid` afina o BPM e acha onde cai uma
  batida (`SongAnalysis.beatMs`, 5º campo opcional do texto gravado; `FeatureExtractor.ONSET_DELAY_FRAMES` foi
  medido com áudio sintético). O BPM pode ser digitado (`SongAnalysis.withBpm`).
- Click e contagem: `Click` guarda os ajustes (ligar o click e a contagem não fica salvo, de propósito; volume,
  saída e batidas ficam em `Settings`). `ClickProcessor` é um `AudioProcessor` de cada deck (via
  `ClickRenderersFactory`): soma o click na amostra certa, antes do Sonic (segue velocidade e fades), e separa os
  lados; `ClickSink` lhe passa o ponto da música de cada pedaço (tempo − `setOutputStreamOffsetUs`). Roda na
  thread de áudio do ExoPlayer: nenhuma exceção pode sair dele. A grade de cada deck é posta em `switchTo()` e
  quando `SongSettings.analyses` muda. A contagem (`CountIn`, AudioTrack próprio) só acontece em `switchTo()`
  sem `auto`, sem `seekMs` e com nada soando: o deck fica pronto e parado, e `completeSwitch()` vem quando o
  AudioTrack chega ao ponto de entrada (`Metronome.countInStartMs`), com fade de 15 ms. `cancelPendingSwitch()`
  cancela a contagem.
- `update/`: `Updater` compara o `versionName` ("1.N", N = número do build no GitHub) com a última Release, baixa o
  APK e o entrega ao `PackageInstaller`. APK compilado no PC é "1.0" e não procura atualização sozinho.

## Cuidados

- Instalar uma atualização fecha o app: só com o toque do usuário e nunca com música tocando.
- O `Updater` depende da tag `build-N` e do nome `PlayerAll.apk` do workflow: mudar um deles deixa os celulares
  sem atualização. Mantenha `versionCode = 1`, que permite voltar a uma versão anterior.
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
- O download, o corte e a análise rodam no mesmo processo da música: nenhuma exceção deles pode escapar, e o yt-dlp e
  a recodificação rodam em prioridade baixa.
- O Python vai no APK só para `arm64-v8a` (`excludes` no Gradle). Não troque por `abiFilters`:
  o app deixaria de instalar em celulares de 32 bits.
- Passe ao yt-dlp só URLs montadas com os IDs de `YoutubeLink`, nunca o texto recebido.
- `minSdk` é 26: proteja APIs mais novas com `Build.VERSION.SDK_INT`.

## Convenções

- Textos da interface, comentários e commits em português. Os textos ficam direto no Compose.
- Tema sempre escuro; use as cores de `MaterialTheme.colorScheme`, definidas em `ui/Theme.kt`.
- Prefira soluções simples, sem dependências novas sem necessidade: o APK tem cerca de 20 MB,
  quase tudo do Python e do yt-dlp.

## Plano e próximos passos

O que falta fazer e testar fica só em `docs/scope/scope.md` (fonte única; não liste pendências aqui).
Siga o fluxo das skills: `/scope` para ver onde estamos e planejar, `/architect` quando há decisão a tomar,
`/develop` para construir, `/check verify` (o roteiro de teste no celular de cada funcionalidade) e `/sync` no fim.
Funções novas entram na aba "Avançado".
