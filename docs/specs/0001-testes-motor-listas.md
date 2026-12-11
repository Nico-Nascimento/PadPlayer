# 0001. Testes do motor e das listas no PC

**Date**: 2026-12-10
**Status**: Proposed

## Summary

Hoje a troca de música, o fade, o avanço na música e a repetição de trecho só podem ser testados no celular, porque o `PlayerEngine` cria e usa o ExoPlayer direto. A decisão é colocar a lógica do motor numa classe que recebe "decks" (os dois players) e um "ambiente" (avisos, serviço, ajustes) por interfaces pequenas. Nos testes, entram um deck falso e um relógio virtual (o tempo do teste avança na hora, sem esperar de verdade). Os testes também rodam no GitHub Actions: se um falhar, nenhuma Release sai.

## Context

O app é usado ao vivo no culto. Silêncio inesperado, corte seco ou volume saltando são os piores bugs, e eles nascem quase sempre no `PlayerEngine`: dois decks, uma troca pendente que pode falhar, fades que podem ser cancelados no meio, toques rápidos do usuário enquanto uma música carrega. Cada mudança nesse código hoje só é conferida seguindo roteiros no celular, o que é lento e deixa passar combinações raras (ex.: anterior durante uma contagem, seek durante um crossfade).

O motor é um `object` que constrói os ExoPlayers em `init()` e chama direto `Toast`, `SystemClock`, `ContextCompat.startForegroundService`, `Settings`, `SongSettings`, `Click` e `CountIn`. Nada disso roda no `testDebugUnitTest` (JVM pura, sem Android). Os fades medem o tempo com `SystemClock.uptimeMillis()` e esperam com `delay(16)`, então testar um fade de 4 s esperaria 4 s de verdade.

O `PlaylistStore` tem o mesmo problema em escala menor: só depende do Android para achar `filesDir` e mostrar o `Toast`. O `PlaylistFile` já é testado, mas as operações sobre ele (criar, remover linhas, mover) e a garantia de que cada mudança é gravada não são.

O GitHub Actions publica uma Release a cada push na `main` rodando só `assembleRelease`. Os testes que já existem não rodam lá: um push que quebre uma regra testada chega aos celulares do mesmo jeito.

## Requirements

**User stories**:
- Como quem mantém o app, quero que uma mudança que quebre a troca ou o fade falhe num teste no PC, para não descobrir isso no culto.
- Como quem mantém o app, quero que nenhuma Release seja publicada com teste falhando.
- Como quem usa o app ao vivo, quero que tornar o motor testável não mude nada no som.

**Acceptance criteria**:

Troca de música
- **AC-1**: Se a próxima música não abre (erro no deck, ou termina sem ficar pronta), a atual continua no mesmo volume (a última escrita de volume do deck ativo é igual a `State.volume` e não há escrita nova nele), fila e índice do `State` não mudam, e aparece o aviso.
- **AC-2**: No "seguir lista", se a próxima não abre, o motor tenta a seguinte que ainda não falhou; se nenhuma abre, a reprodução termina quando a atual acaba (`isPlaying` falso, serviço parado).
- **AC-3**: Toques rápidos: vários "próxima" antes de a música carregar fazem entrar só a última pedida; play/pause durante o carregamento cancela a troca e a música que carregava nunca entra depois.
- **AC-4**: Uma troca concluída cruza os decks: a antiga sai e a nova entra no tempo do fade configurado, e a antiga para ao fim do fade.
- **AC-5**: Tirar o fone pausa os dois decks e cancela a troca pendente; erro no deck ativo deixa `isPlaying` falso e mostra o aviso.

Fade e crossfade
- **AC-6**: Pausar com fade deixa `isPlaying` falso já no início, o volume desce pela curva até 0 no tempo do fade, e só então o deck pausa.
- **AC-7**: Um fade cancelado não executa o `onDone`: pausar e retomar no meio do fade não deixa o deck pausado depois.
- **AC-8**: `stopWithFade` leva os decks que soam a 0 e só depois para o serviço; `stopNow` para tudo e zera o volume na hora.
- **AC-9**: Em todos os testes do motor, um checador comum confirma depois de cada ação e de cada passo do relógio: o volume de um deck soando nunca salta (invariantes em *Feature design*), nunca há dois decks soando fora de um crossfade, e fila e índice só mudam na troca concluída.

Avanço na música e repetição
- **AC-10**: Avançar tocando põe a mesma música no outro deck já na nova posição, com fade de no máximo 1 s; pausado, muda a posição direto no deck ativo, sem tocar.
- **AC-11**: Com trecho em repetição, a volta ao início começa `LOOP_LEAD_MS` antes do fim do trecho e o "seguir lista" não avança; seek para fora do trecho, trocar de música ou parar solta a repetição.
- **AC-12**: Em velocidade diferente de 100% (ex.: 50% e 150%), o avanço do "seguir lista" e a antecipação da repetição continuam no tempo real certo.

Contagem
- **AC-13**: A contagem só acontece começando do silêncio, sem `auto` e sem `seekMs`; a música entra quando a contagem termina; play/pause ou outra música durante a contagem a cancelam e a música não entra depois.

Listas
- **AC-14**: Criar, renomear, apagar, adicionar músicas, posicionar uma baixada, remover linhas pela chave e mover são gravados e aparecem iguais ao ler o arquivo de novo; uma operação que não muda nada não grava (conferido por um contador de gravações).
- **AC-15**: Se gravar falhar, o aviso é mostrado e a lista em memória continua com a mudança. Nos testes, a falha vem de um `playlists.json` que é uma pasta (tirar a permissão de escrita não funciona no Windows nem no CI).

Entrega
- **AC-16**: O GitHub Actions roda `testDebugUnitTest` antes do `assembleRelease`; se um teste falhar, nenhuma Release é publicada. Confirmado uma vez numa branch com um teste falhando de propósito, antes de depender disso na `main`.
- **AC-17**: A refatoração do motor vai num commit sem mudança de comportamento, e o roteiro curto no celular (em *Build plan*) passa antes do push.
- **AC-18**: Um teste que ache um bug real do motor fica marcado com `@Ignore("motivo")`, e o bug entra no scope para uma correção à parte com `/debug`; nenhuma correção de comportamento entra nesta fatia.

## Options considered

### Option 1: Deck falso e relógio virtual

A lógica do `PlayerEngine` vai para uma classe que recebe os dois decks, o ambiente e o `CoroutineScope`. Uma interface pequena (`Deck`) cobre só o que o motor usa do ExoPlayer; outra (`PlayerEnv`) cobre aviso, serviço, ajustes, tom, velocidade, análise, contagem e relógio. Nos testes, um deck falso simula carregar, ficar pronto, falhar, tocar e terminar, e `kotlinx-coroutines-test` faz o tempo andar na hora.

**Pros**:
- Testa o motor de verdade, inclusive a ligação entre as partes (troca pendente, fades cancelados, callbacks fora de ordem).
- Testes rápidos e determinísticos (sempre o mesmo resultado): 4 s de fade rodam em milissegundos.
- Cada teste cria um motor novo, sem estado global vazando.

**Cons**:
- Refatora o código mais sensível do app; um erro nessa passagem muda o som ao vivo.
- O deck falso é um modelo do ExoPlayer: se ele não imitar algo (ex.: a ordem dos callbacks), um bug passa.
- Uma dependência nova de teste.

### Option 2: Extrair só regras puras

Como foi feito com `PlayOrder`: tirar do motor funções puras (curva do fade, o que fazer quando a troca falha, quando avançar no "seguir lista") e testar só elas.

**Pros**:
- Refatoração pequena, risco baixo.
- Testes muito simples de ler.

**Cons**:
- Não pega os bugs mais prováveis, que estão na ligação entre as peças (um `onDone` que roda depois de cancelado, uma troca que entra depois de cancelada).
- Não cumpre o "uma mudança que quebre a troca ou o fade falha num teste".

### Option 3: Robolectric com ExoPlayer real

Rodar o ExoPlayer de verdade no PC com Robolectric (simula o Android na JVM) e os utilitários de teste do Media3, com arquivos de áudio de teste.

**Pros**:
- Mais fiel: o ExoPlayer real, sem modelo.
- Quase nenhuma refatoração.

**Cons**:
- Dependências de teste grandes, testes lentos.
- Controlar o tempo do áudio no Robolectric é frágil; fades e callbacks ficam difíceis de tornar determinísticos.
- Ainda exigiria tirar `Toast`, serviço e `CountIn` (AudioTrack) do caminho.

## Decision

**Chosen option**: Option 1: Deck falso e relógio virtual

A lógica do motor passa para `PlayerCore`, uma classe que recebe `Deck`s, um `PlayerEnv` e o scope; `PlayerEngine` continua o `object` que a UI e o serviço usam e só repassa as chamadas, e os testes usam deck falso, ambiente falso e `kotlinx-coroutines-test`.

## Rationale

O pedido do scope é que "uma mudança que quebre a troca ou o fade falhe num teste". Os bugs que doem ao vivo raramente estão numa conta isolada; estão em sequências: tocar de novo enquanto a próxima carrega, um fade cancelado que ainda pausa o deck, uma contagem que termina depois de cancelada. Só a opção 1 exercita essas sequências no PC. A opção 2 deixaria exatamente esses casos de fora, e a opção 3 troca o modelo do ExoPlayer por fragilidade de tempo e dependências pesadas, sem resolver `Toast`, serviço e `CountIn`.

O custo da opção 1 é o risco da refatoração. Ele é contido de três formas, todas escolhidas por você: a refatoração vai num commit só, sem mudança de comportamento; um roteiro curto no celular passa antes do push; e bugs que os testes acharem são anotados e corrigidos à parte, para nunca misturar "tornar testável" com "mudar o som".

Classe nova em vez de `object` com init de teste: com um `object`, todo teste divide o mesmo estado (troca pendente, `failedUris`, decks), e um reset esquecido faz um teste passar ou falhar por causa do anterior. O segundo lugar foi esse `object` com reset, que muda menos código. `kotlinx-coroutines-test` em vez de um agendador próprio: é da mesma família das coroutines que o app já usa, entra só nos testes (não no APK), e escrever um agendador falso correto é um projeto em si.

## Feature design

**Estrutura** (pacote `player/`):

- `Deck` (interface): o que o motor usa de um ExoPlayer.
  - `var volume: Float`, `val playWhenReady: Boolean`, `val state: DeckState` (`IDLE`, `BUFFERING`, `READY`, `ENDED`)
  - `val positionMs: Long`, `val durationMs: Long` (0 quando desconhecida), `val isSeekable: Boolean`, `val hasMedia: Boolean`, `val uri: String?`
  - `var repeatOne: Boolean`, `val speed: Float`, `fun setParams(speed: Float, pitch: Float)`
  - `fun load(uri: String, startMs: Long)`, `prepare()`, `play()`, `pause()`, `stop()`, `seekTo(ms: Long)`
  - `fun setClickGrid(bpm: Float?, beatMs: Long?)` (sem o tipo `ClickProcessor.Grid`, para o `ClickProcessor` do Media3 não entrar nos testes)
  - `var listener: DeckListener?` com `onStateChanged(state)`, `onError()`, `onBecomingNoisy()`
  - Depois de `stop()`: estado `IDLE`, mas `hasMedia`, `uri` e `positionMs` continuam (como no ExoPlayer; `resumeWithFade`, `applyParams` e a grade do click dependem disso). Depois de `load()`: `IDLE`, posição em `startMs`.
- `ExoDeck`: implementação real sobre `ExoPlayer` + `ClickProcessor`. Monta o `MediaItem` com `MediaItem.fromUri` e a `ClickProcessor.Grid` a partir de `bpm` e `beatMs`, e traduz o `Player.Listener` para `DeckListener` (o barulho vem de `onPlayWhenReadyChanged` com `PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY`). Toda a configuração de hoje (atributos de áudio sem foco, `setHandleAudioBecomingNoisy`, wake lock, extratores com CBR) fica aqui. Conversões que nenhum teste no PC cobre (entram no roteiro do celular): `C.TIME_UNSET` ou duração negativa vira 0; `currentPosition` negativa vira 0; `Player.STATE_*` para `DeckState`; `repeatOne` para `REPEAT_MODE_ONE`/`REPEAT_MODE_OFF`; `mediaItemCount > 0` para `hasMedia`; `currentMediaItem?.localConfiguration?.uri` para `uri`.
- `PlayerEnv` (interface): tudo que não é deck.
  - Ajustes: `fadeSeconds`, `volume`, `repeatMode` (leitura inicial) e `saveFadeSeconds`, `saveVolume`, `saveRepeatMode`
  - Por música: `pitch(uri)`, `speed(uri)`, `analysis(uri): SongAnalysis?`, `analyses: Flow<Map<String, SongAnalysis>>`, `savePitch(uri, st)`, `saveSpeed(uri, pct)`
  - Contagem: `countInOn: Boolean`, `countInBeats: Int`, `startCountIn(bpm, beatMs, beats, speed, volume, onEntry)`, `cancelCountIn()`
  - Fora do motor: `warn(text, long: Boolean)`, `startService()`, `stopService()`, `serviceRunning: Boolean`
  - Relógio: `nowMs(): Long`
- `AndroidPlayerEnv`: implementação real, que repassa para `Settings`, `SongSettings`, `Click`, `CountIn`, `Toast`, `PlayerService` e `SystemClock.uptimeMillis()`.
- `PlayerCore(decks: List<Deck>, env: PlayerEnv, scope: CoroutineScope, state: MutableStateFlow<State>)`: o corpo atual do `PlayerEngine`, linha por linha, trocando só as chamadas diretas pelas interfaces. Não importa nada de `android.*` (um teste confere isso lendo o arquivo). Em `start()`, põe um ouvinte em cada deck, com o índice dele; o ouvinte compara esse índice com `active` na hora em que o aviso é entregue, como hoje. Depois lê os ajustes iniciais, começa a observar `env.analyses` e o laço do `tick()` a cada 200 ms. `@VisibleForTesting internal val activeDeck: Int` para o checador.
- `PlayerEngine` (`object`): guarda o `MutableStateFlow<State>` (para `state` existir antes do `init`, como hoje) e `serviceRunning`; em `init()` cria dois `ExoDeck`, um `AndroidPlayerEnv` e `PlayerCore(..., MainScope(), _state)`. Cada função pública só repassa. `State`, `Loop` e `RepeatMode` saem para `player/PlayerState.kt` e `PlayerEngine` mantém `typealias`es com os nomes de hoje, para a UI não mudar e os testes não carregarem o `object` (que cria um `MainScope`).
- `PlaylistStore`: ganha `internal fun init(dir: File, warn: (String) -> Unit)`, que guarda o `warn` (o aviso deixa de usar `app` direto) e recarrega `_playlists`, para cada teste começar do zero; o `init(context)` de hoje chama esse com `filesDir` e o `Toast`. Para o contador de gravações de **AC-14**, `PlaylistStore` aceita no mesmo `init` um `save: (List<Playlist>) -> Boolean` opcional, que por padrão é `file.save`; o teste o envolve e conta. `placeInOrder` (em `download/`) é puro e roda nos testes.

**Arquivos de teste** (em `app/src/test/.../player/` e `.../data/`):
- `FakeDeck`: simula o ExoPlayer a partir de um catálogo `FakeMedia(uri, durationMs, broken = false, loadMs = 50)`. Contrato:
  - Depois de `prepare()`, fica `READY` em `loadMs` (ou dá erro, se `broken`).
  - Posição calculada na hora: base + tempo virtual passado × `speed`, só andando em `READY` com `playWhenReady`; a base é refeita a cada mudança de estado, de `playWhenReady` e de velocidade (`setParams` vale a partir da chamada). Ao chegar na duração: `ENDED` com posição = duração (ou volta a 0 com `repeatOne`).
  - Os avisos são entregues por `scope.launch`, depois da chamada que os causou, em ordem de chegada, como o ExoPlayer faz pela thread principal; nunca dentro dela.
  - Cada `load()` aumenta um número de carga; `stop()` e `load()` descartam os avisos ainda não entregues de cargas anteriores (um "pronto" atrasado nunca conclui a troca errada).
  - `stop()` e `load()` seguem o contrato da interface `Deck` acima.
  - Registra cada escrita de volume, cada `stop()` e `pause()` com o tempo e se o deck soava logo antes.
  - Helpers: `endWithoutReady()`, `failNow()`. `becomingNoisy()` é do harness e dispara nos dois decks, como no app.
- `FakePlayerEnv`: ajustes em campos, avisos numa lista, contagem registrada (o teste chama `finishCountIn()`), serviço com contador, `nowMs()` = `testScheduler.currentTime`.
- `EngineHarness`: monta `PlayerCore` com dois `FakeDeck` e `FakePlayerEnv` dentro de `runTest`, num scope `CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler)` (como o `MainScope`, uma exceção não cancela o resto); o handler guarda as exceções numa lista que cada teste confere vazia no fim, e o scope é cancelado no fim do teste. `advance(ms)` anda em passos de 16 ms; o checador roda depois de `runCurrent()` em cada passo e depois de cada ação (o `isFading` só atualiza dentro da coroutine do fade).
- Testes: `EngineSwitchTest`, `EngineFadeTest`, `EngineSeekLoopTest`, `EngineCountInTest`, `PlaylistStoreTest`.

**Value sourcing**:
| Action | Value produced / displayed | Source |
|---|---|---|
| fade | tempo decorrido | `env.nowMs()`: `SystemClock.uptimeMillis()` no app, `testScheduler.currentTime` nos testes |
| fade, troca | duração do fade | `State.fadeSeconds`, lido de `env.fadeSeconds` em `start()` |
| troca | volume alvo | `State.volume`, lido de `env.volume` |
| troca | velocidade e tom do deck | `env.speed(uri)` e `env.pitch(uri)`, via `Tempo.factor` e `Transpose.pitchFactor` |
| troca | contagem ou não | `env.countInOn`, `env.analysis(uri)?.hasBeat`, decks soando |
| contagem | bpm, batida, batidas, velocidade | `env.analysis(uri)`, `env.countInBeats`, `env.speed(uri)` |
| click | grade do deck | `env.analysis(deck.uri)`, atualizada quando `env.analyses` muda |
| tick | posição, duração, velocidade | `deck.positionMs`, `deck.durationMs`, `deck.speed` do deck ativo |
| checador | qual deck é o ativo | `PlayerCore.activeDeck` (só para testes) |
| deck falso | duração e se abre | catálogo `FakeMedia` de cada teste |
| listas | pasta e aviso | `init(dir, warn)`: `filesDir` e `Toast` no app, `TemporaryFolder` e lista nos testes |

**Key invariants** (o checador de **AC-9**):
- **"Soando"** é avaliado no estado do deck logo antes de cada escrita, `stop()` ou `pause()`: `playWhenReady`, `READY` e volume acima de 0,001. Assim, `volume = 0f` num deck já parado (em `switchTo`) ou já pausado (seek pausado) não conta.
- **Volume sem salto**: num deck soando, duas escritas seguidas de volume diferem no máximo 0,1. O fade mais curto que se aplica (300 ms) anda cerca de 0,08 por passo de 16 ms; o ajuste de fade vai de 0,5 s a 15 s (`PlayerPanel`). Exceções: a entrada depois da contagem (15 ms, de 0 ao volume, de propósito), `setVolume` do usuário, e `stopNow`.
- **Sem corte seco**: `stop()` ou `pause()` num deck soando com volume acima de 0,1 é falha, exceto em `stopNow`.
- **Um deck só**: dois decks soando só quando `State.isFading` é verdadeiro (conferido depois de `runCurrent()`).
- **Fila e índice**: `State.queue` e `State.index`, comparados por valor, só mudam no mesmo passo em que `activeDeck` troca, e depois disso o deck ativo tem a `uri` de `State.current`. Um seek reescreve a mesma fila e o mesmo índice, e isso não conta como mudança.

**Bug conhecido que o checador vai achar**: "próxima" ou "anterior" durante um crossfade chamam `switchTo()`, que faz `stop()` e `volume = 0f` no deck inativo, e esse deck ainda é a música que está saindo em fade. Ela é cortada seco. Só o `seekInternal` tem a saída rápida (`QUICK_FADE_MS`). Pela **AC-18**, o teste que mostra isso entra com `@Ignore` e o bug vai para o scope e para `/debug`; a refatoração não o corrige.
- Nenhuma exceção escapa do motor (o `runTest` falha se escapar).

**Security model**: não se aplica; tudo roda local, sem dados de usuário.

**Configuration required**: nenhuma variável nova. Dependência só de teste: `testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")`, mesma versão das coroutines do app.

**Critical test scenarios**:
- Happy path: tocar a lista, "próxima", crossfade completo com volumes cruzando e a antiga parada no fim, verifies **AC-4**, **AC-9**
- Falha: "próxima" para uma `broken`, a atual segue no mesmo volume e o aviso aparece, verifies **AC-1**
- Falha no "seguir lista": as duas seguintes `broken`, entra a terceira; todas `broken`, termina no fim da atual, verifies **AC-2**
- Toques rápidos: três "próxima" em 30 ms, entra só a terceira; play/pause durante o carregamento e o deck carregado nunca sobe de volume, verifies **AC-3**
- Fade cancelado: pausar, retomar aos 40% do fade, avançar 10 s, o deck continua tocando, verifies **AC-7**
- Loop com "seguir lista": a lista não avança em 5 voltas; a 50% de velocidade a volta começa no ponto certo, verifies **AC-11**, **AC-12**
- Contagem cancelada: começar com contagem, "próxima" antes de `finishCountIn()`, terminar a contagem antiga, nada entra, verifies **AC-13**
- Listas: cada operação, recarregar do arquivo, comparar; pasta onde não dá para gravar, aviso, verifies **AC-14**, **AC-15**

## Build plan

Ordem de Skateboard: primeiro o que já protege as Releases sozinho, depois a refatoração isolada, e então os testes crescendo do caminho feliz para as falhas.

1. No workflow, rodar `gradle testDebugUnitTest assembleRelease` no passo que hoje só compila, e conferir que a publicação da Release vem depois dele. Confirmar numa branch com um teste falhando de propósito que nenhuma Release sai, satisfies **AC-16**
2. `PlaylistStore.init(dir, warn)` e `PlaylistStoreTest` com `TemporaryFolder`, satisfies **AC-14**, **AC-15**
3. Commit só de refatoração: `Deck`, `ExoDeck`, `PlayerEnv`, `AndroidPlayerEnv`, `PlayerCore`, e `PlayerEngine` repassando. Sem mudar nenhuma regra, constante ou ordem de chamadas; `assembleRelease` passando, satisfies **AC-17**
4. Base dos testes: dependência `kotlinx-coroutines-test`, `FakeDeck`, `FakePlayerEnv`, `EngineHarness` com o checador e um teste do caminho feliz (tocar e "próxima"), satisfies **AC-4**, **AC-9**
5. `EngineSwitchTest`: falhas, "seguir lista" pulando as que não abrem, toques rápidos, fone e erro no deck ativo, satisfies **AC-1**, **AC-2**, **AC-3**, **AC-5**
6. `EngineFadeTest`: pausa, fade cancelado, `stopWithFade`, `stopNow`, satisfies **AC-6**, **AC-7**, **AC-8**
7. `EngineSeekLoopTest`: seek tocando e pausado, repetição, velocidades, satisfies **AC-10**, **AC-11**, **AC-12**
8. `EngineCountInTest`, satisfies **AC-13**
9. Bugs achados nos passos 4 a 8: `@Ignore("motivo")` no teste e uma linha no scope para `/debug`, satisfies **AC-18**
10. Roteiro curto no celular antes do push: tocar da lista, "próxima" e "anterior" com crossfade, pausar e retomar no meio do fade, seek tocando e pausado (também num MP3 sem índice de posições), "seguir lista" até a troca automática, *Repetir música* voltando ao começo, repetição de trecho, mudar tom e velocidade tocando, click e contagem, tirar o fone, música que não abre, parar com fade e parar na hora. Cobre as conversões do `ExoDeck` que os testes não veem, satisfies **AC-17**

## Consequences

**Positive**:
- Troca, fade, seek, repetição e contagem passam a ter testes que rodam em segundos no PC.
- Nenhuma Release sai com teste falhando, nem os que já existem.
- Mudanças futuras no motor ficam mais baratas: um caso novo vira um teste, não um roteiro no celular.

**Negative / tradeoffs**:
- A refatoração toca o código mais sensível do app. Se algo escapar do roteiro curto, o efeito é ao vivo; o caminho de volta é reverter um commit.
- O `FakeDeck` é um modelo: os testes provam o motor contra esse modelo, não contra o ExoPlayer. Som, decodificação e tempo real de áudio continuam só no celular.
- O workflow fica um pouco mais lento (os testes rodam antes de compilar), e um teste instável bloqueia qualquer Release, até uma correção urgente; os testes de `analysis/` com áudio sintético são os primeiros a observar.
- `ExoDeck` e `AndroidPlayerEnv` não têm teste no PC; a equivalência com o código de hoje só é conferida no roteiro do celular.
- Mais um nível de indireção: quem lê o `PlayerEngine` precisa abrir o `PlayerCore`.

**Neutral**:
- O CLAUDE.md precisa mudar: a arquitetura do `PlayerEngine` (núcleo em `PlayerCore`, decks e ambiente por interface) e a lista de testes automatizados.
- Uma dependência nova, só de teste.

## Follow-up

- [ ] Atualizar o CLAUDE.md (arquitetura do motor e lista de testes) no `/sync` depois da construção.
- [ ] Bugs que os testes acharem viram linhas no scope para `/debug`, cada um com seu teste ainda `@Ignore`. O primeiro já é conhecido: "próxima"/"anterior" durante um crossfade cortam seco a música que está saindo.
