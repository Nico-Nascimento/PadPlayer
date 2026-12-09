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
  (`YoutubeLink`, `DownloadRules`), as do corte (`TrimRules`), as do tom (`Transpose`), as da velocidade (`Tempo`)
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
  Se falhar, `onSwitchFailed()` mantém o atual. Fila e índice do `State` só mudam na troca concluída.
  `seekTo()` usa o mesmo caminho quando está tocando (mesma música no outro deck, `seekMs`), com fade curto;
  pausado, muda a posição direto no deck ativo.
  A ordem de próximo/anterior (com ou sem aleatório) vem de `PlayOrder`; a fila em si nunca é embaralhada.
  Tom e velocidade (`PlaybackParameters`, regras em `Transpose` e `Tempo`) são postos no deck em `switchTo()`,
  conforme a música; `setPitch()`/`setSpeed()` mudam ao vivo só os decks com a mesma URI (no seek em crossfade, os
  dois). Posições e durações são da música; fades contam em tempo real: compare os dois com `Tempo.realMs()`/
  `mediaMs()` e `State.speed` (avanço do "seguir lista", `maxSeekMs()`, antecipação do loop, barra da notificação).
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
- `download/`: `Downloader` é a fila (um por vez) e expõe o estado; `DownloadService` só mantém o app vivo
  e notifica. `YtDlp` executa o yt-dlp (Python, em outro processo) e o atualiza uma vez por dia, voltando à
  versão anterior se a nova não abrir. `AudioRemuxer` reempacota o AAC em M4A comum, no lugar do FFmpeg.
  `DownloadStore` grava em `Music/PlayerAll` e guarda, em `yt_downloads`, o que já foi baixado.
  `Covers` acha a capa da notificação: a do arquivo ou a miniatura do vídeo, guardada em `cacheDir/covers`.
- `trim/`: `Trimmer` expõe o estado do corte (um por vez); `AudioTrimmer` decodifica com o `MediaCodec`, corta,
  aplica os fades (`TrimRules`) e codifica de novo em AAC/M4A, em prioridade baixa. O resultado é uma música nova,
  gravada por `DownloadStore.saveAudio()`; o original nunca é alterado. `ui/TrimUi` tem a tela e um ExoPlayer
  próprio para a prévia, que só toca com o `PlayerEngine` parado.
- `analysis/`: `Analyzer` expõe o estado da detecção de BPM e tom (uma por vez) e grava o resultado em
  `SongSettings` (`SongAnalysis`). `AudioAnalyzer` decodifica com o `MediaCodec` em mono ~11 kHz, em prioridade baixa;
  `FeatureExtractor` (curva de ataques e notas, sem guardar a música), `BpmDetector` (autocorrelação) e
  `KeyDetector` (perfis Krumhansl-Kessler) não dependem do Android. `BeatGrid` afina o BPM e acha onde cai uma
  batida (`SongAnalysis.beatMs`, 5º campo opcional do texto gravado; `FeatureExtractor.ONSET_DELAY_FRAMES` foi
  medido com áudio sintético).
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

## Próximos passos

Remova cada item daqui quando estiver concluído.

1. **Mais testes automatizados**: cobrir a troca de música (próxima apagada ou corrompida, toques rápidos),
   o avanço na música, as operações das listas (`PlaylistStore`) e a lógica de fade/crossfade.
2. **Testar o download do YouTube no celular** (feito e compilado, mas ainda não executado em um aparelho):
   um vídeo, uma playlist com vídeo privado, "Compartilhar", cancelar, ficar sem internet no meio, baixar com
   música tocando e a tela apagada, e avançar em um M4A baixado. Os erros do yt-dlp saem no logcat (`YtDlp`).
3. **Testar as listas no celular** (feito e compilado, mas ainda não executado em um aparelho): arrastar do começo
   ao fim de uma lista longa e de volta, arrastar a primeira linha visível, segurar a alça sem mover (nada muda),
   remover uma e várias com confirmação, e fazer tudo isso com música tocando.
4. **Testar a notificação no celular** (feita e compilada, mas ainda não executada em um aparelho): os cinco botões,
   arrastar a barra (tocando, pausado e durante o fade), a volta ao início no loop, a capa com e sem internet,
   a tela de bloqueio, os botões do fone e, se possível, um Android 12 ou anterior.
5. **Testar a atualização pelo app no celular** (feita e compilada, mas ainda não executada em um aparelho): precisa de
   duas versões publicadas com o `Updater`. Ver a permissão na primeira vez, cancelar a confirmação, ficar sem
   internet no meio e começar a tocar durante o download (não pode instalar).
6. **Testar o corte no celular** (feito e compilado, mas ainda não executado em um aparelho): cortar um MP3 e um M4A
   baixado, conferir que o trecho começa e termina no ponto escolhido (sem estalo), os fades, cancelar no meio,
   cortar com música tocando (sem engasgo no som), a prévia bloqueada com música tocando, girar a tela no editor
   e, se possível, um Android 8 ou 9 (permissão para gravar). Os erros saem no logcat (`Trimmer`).
7. **Testar o player recolhível no celular** (feito e compilado, mas ainda não executado em um aparelho): tocar e
   arrastar a alça e o nome para recolher e abrir, conferir que os botões do modo recolhido não abrem o painel sem
   querer, que a barra de tempo e o volume não recolhem, e que o estado se mantém ao ir e voltar de "Cortar música".

8. **Testar a mudança de tom no celular** (feita e compilada, mas ainda não executada em um aparelho): subir e
   descer tocando (sem corte nem estalo), mudar e avançar na música (os dois decks no mesmo tom), trocar de música
   (cada uma com o seu tom), fechar e abrir o app (o tom continua salvo), qualidade em ±3 e ±6, e um MP3 e um M4A.
9. **Testar as seções no celular** (feitas e compiladas, mas ainda não executadas em um aparelho): marcar tocando
   (o ponto é o do toque), pular tocando e pausado, repetir um trecho várias vezes (a emenda soa bem, sem buraco),
   repetir a última seção da música com *Seguir lista* (não pode avançar), soltar pela aba, pelo painel aberto e
   pelo recolhido, trocar de música repetindo, editar e excluir, e repetir com o tom mudado.
10. **Testar a velocidade no celular** (feita e compilada, mas ainda não executada em um aparelho): mudar tocando
    (sem corte), 50% e 150% junto com o tom mudado, *Seguir lista* a 50% e a 150% (o crossfade começa no tempo certo
    antes do fim), repetir trecho em velocidade alterada (a emenda continua no fim do trecho) e a barra da
    notificação andando no ritmo certo.
11. **Testar a detecção de BPM e tom no celular** (feita e compilada, mas ainda não executada em um aparelho): várias
    músicas conhecidas (lenta, rápida, ao vivo, MP3 e M4A), conferindo BPM e tom; um pad (deve dar *Sem pulso claro*;
    os limites `MIN_PULSE` e `MIN_ONSET_SD` de `BpmDetector` foram calibrados só com áudio sintético); analisar com
    música tocando (sem engasgo no som), cancelar no meio e o tempo que leva numa música de 5 min.
12. **Testar o click e a contagem no celular** (feitos e compilados, mas ainda não executados em um aparelho):
    o click cai nas batidas do começo ao fim de músicas de estúdio (MP3 e M4A; se vier deslocado igual em todas,
    ajustar `ONSET_DELAY_FRAMES`), seguir no avanço, na repetição de trecho, a 75% e 125% e com o tom mudado;
    ligar e desligar tocando; *Click na esquerda/direita* num fone (música em mono do outro lado); a contagem
    entrando na batida (tocar pela lista, pelo ▶ depois de parar), cancelar no meio com ▶ e com outra música,
    e conferir que não há contagem no "seguir lista" nem por cima de outra música. Erros no logcat (`CountIn`).

### Funções novas (ideias inspiradas no Moises, em ordem de prioridade)

As funções novas entram na aba "Avançado". Nenhuma pendente no momento.

Descartados por enquanto: separar instrumentos (modelos de IA de 80 a 300 MB e minutos por música no celular; o
APK passaria de centenas de MB) e cifras/letras automáticas (precisão baixa sem IA pesada; erro ao vivo atrapalha).
