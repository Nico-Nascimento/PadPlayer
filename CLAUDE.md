# Pad Player

App Android que toca pads (MP3 já salvos no celular) durante o louvor. É usado ao vivo:
silêncio inesperado, corte seco ou volume saltando é o pior tipo de bug.
As funções estão descritas no `README.md`; atualize-o quando mudar algo visível ao usuário.

## Compilar

Requer JDK 17 e Android SDK 34 (`local.properties` com `sdk.dir`, fora do Git).
Se `JAVA_HOME` não estiver definido, no Git Bash:

```bash
export JAVA_HOME="$(ls -d "$HOME"/.jdks/jdk-17* | head -1)"
./gradlew compileDebugKotlin   # checagem rápida
./gradlew assembleRelease      # mesmo alvo do GitHub Actions, com R8
```

- APK: `app/build/outputs/apk/release/app-release.apk`
- Antes de um push, rode `assembleRelease`: o R8 pode falhar onde o debug passa.
- **Push na `main` publica uma Release nova.** Só faça push quando for pedido.
- Ainda não há testes automatizados. Som, fade e notificação precisam ser testados no celular.

## Arquitetura

Estado em `object`s globais que expõem `StateFlow`; a UI observa com `collectAsState()`
e chama funções deles. Não há ViewModel, injeção de dependência nem banco de dados.
`PadApp.kt` inicializa `Settings`, `PlaylistStore` e `PadEngine`, nessa ordem
(o motor lê as preferências ao iniciar).

- `PadEngine`: dois ExoPlayers ("decks"). `switchTo()` prepara o deck inativo em volume 0,
  torna-o ativo e cruza os fades.
- `PadService`: só mantém o app vivo em segundo plano e mostra a notificação.
  A lógica de reprodução fica no `PadEngine`.
- `Library`: consulta o MediaStore; atualiza a cada `onResume`.
- `PlaylistStore`: listas em `filesDir/playlists.json`.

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
  por cima do anterior.
- `minSdk` é 26: proteja APIs mais novas com `Build.VERSION.SDK_INT`.

## Convenções

- Textos da interface, comentários e commits em português. Os textos ficam direto no Compose.
- Tema sempre escuro; use as cores de `MaterialTheme.colorScheme`, definidas em `ui/Theme.kt`.
- Prefira soluções simples, sem dependências novas sem necessidade: o APK tem menos de 2 MB.

## Próximos passos

Remova cada item daqui quando estiver concluído.

1. **Silêncio na troca de pad** (`PadEngine.switchTo`): se o próximo arquivo foi apagado ou está
   corrompido, o pad atual faz fade-out mesmo assim. Só tirar o atual quando o novo estiver
   pronto (`STATE_READY`); se der erro, manter o atual tocando e avisar.
   Visto na leitura do código, ainda não reproduzido no celular.
2. **Perda das listas** (`PlaylistStore.load`): se `playlists.json` não puder ser lido, o app abre
   sem listas e a próxima alteração grava por cima do original. Guardar uma cópia do arquivo
   antes de sobrescrever. Também visto só na leitura do código.
3. **Primeiros testes automatizados**: cobrir os dois casos acima, as operações das listas
   e a lógica de fade/crossfade.
4. **Futuro, só quando for pedido: baixar áudio do YouTube em MP3**. Ideia: colar ou compartilhar
   o link, mostrar o progresso e salvar em `Music/PadPlayer`, usando youtubedl-android
   (yt-dlp + FFmpeg). O APK cresce dezenas de MB. Usar só com conteúdo próprio, livre ou autorizado.
