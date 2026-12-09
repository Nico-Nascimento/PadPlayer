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
  (`YoutubeLink`, `DownloadRules`) e as do corte (`TrimRules`).
  Som, fade, notificação, o download e o corte em si precisam ser testados no celular.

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
  A ordem de próximo/anterior (com ou sem aleatório) vem de `PlayOrder`; a fila em si nunca é embaralhada.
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
- O download e o corte rodam no mesmo processo da música: nenhuma exceção deles pode escapar, e o yt-dlp e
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

### Funções novas (ideias inspiradas no Moises, em ordem de prioridade)

8. **Mudar o tom (transposição)**: `PlaybackParameters` do ExoPlayer muda o tom sem mudar a velocidade, sem
   dependência nova. Tom salvo por música na lista (campo novo com `optX`). Os dois decks precisam usar o mesmo tom,
   senão o crossfade desafina. Boa qualidade até ±3 semitons.
9. **Marcadores de seção e loop de trecho**: marcar Intro, Verso, Refrão etc. e pular para eles ao vivo, pelo mesmo
   caminho do `seekTo()` (crossfade curto). Loop de um trecho (ex.: instrumental durante a ministração) até soltar.
   Dá para reaproveitar o editor de `ui/TrimUi` para marcar os pontos.
10. **Ajustar a velocidade (BPM)**: mesmo mecanismo do tom; útil sobretudo no ensaio.
11. **Detectar BPM e tom da música**: análise no celular com o `MediaCodec`, como em `AudioTrimmer`. O BPM costuma
    acertar; o tom erra em músicas com modulação.
12. **Metrônomo e click**: contagem antes de começar e click no BPM detectado. Ideia: click num lado do fone e música
    no outro, para o retorno do baterista (exige separar os canais no app).

Descartados por enquanto: separar instrumentos (modelos de IA de 80 a 300 MB e minutos por música no celular; o
APK passaria de centenas de MB) e cifras/letras automáticas (precisão baixa sem IA pesada; erro ao vivo atrapalha).
