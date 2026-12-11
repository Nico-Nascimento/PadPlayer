# Scope: PlayerAll

App Android que toca músicas e pads (MP3 do celular ou áudio baixado do YouTube) durante o louvor, ao vivo no culto. Silêncio inesperado, corte seco ou volume saltando é o pior tipo de bug, então nada é dado como pronto antes de passar no celular.

**Build approach:** Skateboard (o app já é usado no culto; cada fatia acrescenta uma função sem deixar de ser um player confiável).
**Workflow:** Alpha (depois do `/develop`: `/check verify`, que aqui é o roteiro de teste no celular). Som, fade, notificação e download não rodam no PC; os testes automatizados cobrem só as regras (veja o CLAUDE.md). `/architect` é a primeira parada recomendada quando há uma decisão real, mas você pode pular quando já sabe como construir. Qualquer funcionalidade pode levar sua própria tag para fazer mais ou menos.

_Estas são recomendações para manter a construção organizada, não obrigações. Pule o que não fizer sentido: se você já sabe como construir uma funcionalidade, use `/develop` e pule o `/architect`. Você decide quando algo está `done`._

**Fonte única:** a partir de 2026-12-09, o que falta fazer e testar fica só aqui. O CLAUDE.md guarda a arquitetura e os cuidados; o README, as funções do ponto de vista de quem usa.

**Restrições:** usado ao vivo (nenhuma exceção de download, corte ou análise pode derrubar a música); APK de cerca de 20 MB, sem dependências novas sem necessidade; Android 8.0 ou superior; atualizar o app nunca pode apagar as listas de ninguém.

## At a glance

| # | Feature | Phase | Status |
|---|---------|-------|--------|
| 1 | Player base: músicas do celular, listas, fade e crossfade | Base | existing |
| 2 | Avanço na música e listas protegidas | Base | existing |
| 3 | Compilação e Release pelo GitHub Actions | Base | existing |
| 4 | Baixar áudio do YouTube | Slice 1 | done |
| 5 | Nova edição das listas (arrastar, remover várias) | Slice 2 | done |
| 6 | Player na notificação e ordem aleatória | Slice 2 | done |
| 7 | Atualização pelo próprio app | Slice 3 | done |
| 8 | Cortar música | Slice 4 | done |
| 9 | Player recolhível | Slice 5 | done |
| 10 | Seções: pular e repetir trechos | Slice 6 | done |
| 11 | Mudar o tom | Slice 6 | done |
| 12 | Mudar a velocidade | Slice 6 | done |
| 13 | Detecção de BPM e tom | Slice 6 | done |
| 14 | Click e contagem | Slice 6 | done |
| 15 | Mais testes automatizados | Slice 7 | in-progress |
| 16 | Próxima durante o crossfade sem corte seco | Slice 7 | in-progress |
| 17 | Exportar a faixa alterada | Slice 8 | done |
| 18 | Editar o BPM | Slice 8 | done |
| 19 | Escolher onde há fade | Slice 8 | done |
| 20 | Compartilhar músicas | Slice 9 | in-progress |
| 21 | Equalizador | Slice 10 | in-progress |

## Base

### 1. Player base: músicas do celular, listas, fade e crossfade · existing
Acha os MP3 do celular, monta listas e toca com dois players: pausa com fade, próximo e anterior com crossfade, *Repetir música*, *Seguir lista* e *Tocar 1 vez*, parar com fade ou corte na hora, botões do fone e pausa ao tirar o cabo. Já usado no culto. code in `player/PlayerEngine.kt`, `data/`, `ui/Screens.kt`

### 2. Avanço na música e listas protegidas · existing
Arrastar a barra de tempo passa o som para o novo ponto com crossfade curto; as listas ganham cópia `.bak` e nunca são sobrescritas se o arquivo estiver danificado. code in `player/PlayerEngine.kt`, `data/PlaylistFile.kt`

### 3. Compilação e Release pelo GitHub Actions · existing
Cada push na `main` compila com R8 e publica uma Release com o `PlayerAll.apk`, da qual o celular instala e o `Updater` lê. code in `.github/workflows/`, `app/build.gradle.kts`

## Slice 1: Baixar do YouTube

### 4. Baixar áudio do YouTube · done
Baixar só o áudio de um vídeo ou de uma playlist (que vira lista), também por *Compartilhar*, em segundo plano e sem atrapalhar a música.
**Done when:** vídeo e playlist baixam no celular, falhas não param os outros, cancelar e ficar sem internet terminam sem travar, e baixar com música tocando e a tela apagada não engasga o som.
code in `download/`, `ui/DownloadUi.kt`
- [x] Build it: `/develop baixar áudio do YouTube` (feito antes do scope)
- [x] Verify it no celular: `/check verify baixar áudio do YouTube`
  - Roteiro: um vídeo, uma playlist com vídeo privado, "Compartilhar", cancelar, ficar sem internet no meio, baixar com música tocando e a tela apagada, e avançar em um M4A baixado. Os erros do yt-dlp saem no logcat (`YtDlp`).

## Slice 2: Listas e notificação

### 5. Nova edição das listas (arrastar, remover várias) · done
Mudar a ordem arrastando pela alça, remover uma ou várias com confirmação, sem confundir músicas repetidas na mesma lista.
**Done when:** arrastar em lista longa e remover funcionam com música tocando, e nada muda sem querer.
code in `data/PlaylistRows.kt`, `ui/DragReorder.kt`, `ui/Screens.kt`
- [x] Build it: `/develop nova edição das listas` (feito antes do scope)
- [x] Verify it no celular: `/check verify nova edição das listas`
  - Roteiro: arrastar do começo ao fim de uma lista longa e de volta, arrastar a primeira linha visível, segurar a alça sem mover (nada muda), remover uma e várias com confirmação, e fazer tudo isso com música tocando.

### 6. Player na notificação e ordem aleatória · done
Controlar o app com a tela apagada (capa, barra de tempo, cinco botões) e tocar a lista em ordem aleatória sem embaralhar a fila.
**Done when:** os botões e a barra da notificação funcionam tocando, pausado e no fade, na tela de bloqueio e pelo fone; a capa aparece com e sem internet.
code in `player/PlayerService.kt`, `player/PlayOrder.kt`, `download/Covers.kt`
- [x] Build it: `/develop player na notificação` (feito antes do scope)
- [x] Verify it no celular: `/check verify player na notificação`
  - Roteiro: os cinco botões, arrastar a barra (tocando, pausado e durante o fade), a volta ao início no loop, a capa com e sem internet, a tela de bloqueio, os botões do fone e, se possível, um Android 12 ou anterior.

## Slice 3: Atualização

### 7. Atualização pelo próprio app · done
Avisar de versão nova, baixar e instalar só com o toque do usuário e nunca com música tocando.
**Done when:** a atualização de uma Release para a seguinte instala no celular, e com música tocando ela não acontece.
code in `update/`, `ui/UpdateUi.kt`
- [x] Build it: `/develop atualização pelo app` (feito antes do scope)
- [x] Verify it no celular: `/check verify atualização pelo app`
  - Roteiro (precisa de duas versões publicadas com o `Updater`): ver a permissão na primeira vez, cancelar a confirmação, ficar sem internet no meio e começar a tocar durante o download (não pode instalar).

## Slice 4: Cortar música

### 8. Cortar música · done
Salvar um trecho de uma música como música nova (M4A), com fades nas pontas, sem tocar no original.
**Done when:** o trecho começa e termina no ponto escolhido sem estalo, e cortar com música tocando não engasga o som.
code in `trim/`, `ui/TrimUi.kt`
- [x] Build it: `/develop cortar música` (feito antes do scope)
- [x] Verify it no celular: `/check verify cortar música`
  - Roteiro: cortar um MP3 e um M4A baixado, conferir que o trecho começa e termina no ponto escolhido (sem estalo), os fades, cancelar no meio, cortar com música tocando (sem engasgo no som), a prévia bloqueada com música tocando, girar a tela no editor e, se possível, um Android 8 ou 9 (permissão para gravar). Os erros saem no logcat (`Trimmer`).

## Slice 5: Player recolhível

### 9. Player recolhível · done
Recolher o painel do player para ver mais da lista, deixando anterior, tocar/pausar e próximo à mão.
**Done when:** recolher e abrir funcionam por toque e arraste, sem abrir ou recolher sem querer.
code in `ui/PlayerPanel.kt`
- [x] Build it: `/develop player recolhível` (feito antes do scope)
- [x] Verify it no celular: `/check verify player recolhível`
  - Roteiro: tocar e arrastar a alça e o nome para recolher e abrir, conferir que os botões do modo recolhido não abrem o painel sem querer, que a barra de tempo e o volume não recolhem, e que o estado se mantém ao ir e voltar de "Cortar música".

## Slice 6: Aba Avançado

### 10. Seções: pular e repetir trechos · done
Marcar as partes da música (Intro, Verso, Refrão…), pular para elas ao vivo e repetir um trecho até soltar.
**Done when:** a emenda da repetição soa bem, sem buraco, e repetir com *Seguir lista* nunca avança para a próxima.
code in `data/Sections.kt`, `data/SongSettings.kt`, `ui/AdvancedScreen.kt`
- [x] Build it: `/develop seções` (feito antes do scope)
- [x] Verify it no celular: `/check verify seções`
  - Roteiro: marcar tocando (o ponto é o do toque), pular tocando e pausado, repetir um trecho várias vezes (a emenda soa bem, sem buraco), repetir a última seção da música com *Seguir lista* (não pode avançar), soltar pela aba, pelo painel aberto e pelo recolhido, trocar de música repetindo, editar e excluir, e repetir com o tom mudado.

### 11. Mudar o tom · done
Subir ou descer até 6 semitons sem mudar a velocidade, salvo por música.
**Done when:** mudar o tom tocando não corta nem estala, e cada música guarda o seu tom depois de fechar o app.
code in `player/Transpose.kt`, `player/PlayerEngine.kt`
- [x] Build it: `/develop mudar o tom` (feito antes do scope)
- [x] Verify it no celular: `/check verify mudar o tom`
  - Roteiro: subir e descer tocando (sem corte nem estalo), mudar e avançar na música (os dois decks no mesmo tom), trocar de música (cada uma com o seu tom), fechar e abrir o app (o tom continua salvo), qualidade em ±3 e ±6, e um MP3 e um M4A.

### 12. Mudar a velocidade · done
Tocar de 50% a 150% sem mudar o tom, salvo por música, útil sobretudo no ensaio.
**Done when:** mudar tocando não corta, e *Seguir lista*, repetição de trecho e a barra da notificação continuam no tempo certo em qualquer velocidade.
code in `player/Tempo.kt`, `player/PlayerEngine.kt`
- [x] Build it: `/develop mudar a velocidade` (feito antes do scope)
- [x] Verify it no celular: `/check verify mudar a velocidade`
  - Roteiro: mudar tocando (sem corte), 50% e 150% junto com o tom mudado, *Seguir lista* a 50% e a 150% (o crossfade começa no tempo certo antes do fim), repetir trecho em velocidade alterada (a emenda continua no fim do trecho) e a barra da notificação andando no ritmo certo.

### 13. Detecção de BPM e tom · done
Analisar o arquivo no próprio celular, sem internet, e mostrar o BPM e o tom da música.
**Done when:** músicas conhecidas dão BPM e tom certos (ou a metade/dobro, corrigível), um pad dá *Sem pulso claro*, e analisar com música tocando não engasga o som.
code in `analysis/`
- [x] Build it: `/develop detecção de BPM e tom` (feito antes do scope)
- [x] Verify it no celular: `/check verify detecção de BPM e tom`
  - Roteiro: várias músicas conhecidas (lenta, rápida, ao vivo, MP3 e M4A), conferindo BPM e tom; um pad (deve dar *Sem pulso claro*; os limites `MIN_PULSE` e `MIN_ONSET_SD` de `BpmDetector` foram calibrados só com áudio sintético); analisar com música tocando (sem engasgo no som), cancelar no meio e o tempo que leva numa música de 5 min.

### 14. Click e contagem · done
Um click em cada batida junto com a música (opcionalmente num lado só, para o fone do baterista) e uma contagem antes de a música entrar.
**Done when:** o click cai nas batidas do começo ao fim de músicas de estúdio, e a contagem entra na batida sem nunca soar por cima de outra música nem no "seguir lista".
code in `player/Click.kt`, `player/ClickProcessor.kt`, `player/CountIn.kt`, `player/Metronome.kt`
- [x] Build it: `/develop click e contagem` (feito antes do scope)
- [x] Verify it no celular: `/check verify click e contagem`
  - Roteiro: o click cai nas batidas do começo ao fim de músicas de estúdio (MP3 e M4A; se vier deslocado igual em todas, ajustar `ONSET_DELAY_FRAMES`), seguir no avanço, na repetição de trecho, a 75% e 125% e com o tom mudado; ligar e desligar tocando; *Click na esquerda/direita* num fone (música em mono do outro lado); a contagem entrando na batida (tocar pela lista, pelo ▶ depois de parar), cancelar no meio com ▶ e com outra música, e conferir que não há contagem no "seguir lista" nem por cima de outra música. Erros no logcat (`CountIn`).

## Slice 7: Qualidade

### 15. Mais testes automatizados · in-progress
Cobrir no PC o que hoje só se testa no celular: a troca de música (próxima apagada ou corrompida, toques rápidos), o avanço na música, as operações das listas (`PlaylistStore`) e a lógica de fade e crossfade.
**Done when:** essas regras rodam em `testDebugUnitTest` sem celular, e uma mudança que quebre a troca ou o fade falha num teste.
spec [0001](../specs/0001-testes-motor-listas.md)
- [x] Design it (spec): `/architect mais testes automatizados` (como testar o `PlayerEngine` sem o ExoPlayer de verdade)
- [ ] Build it: `/develop mais testes automatizados`
  - [ ] Testes no CI e testes das listas (`PlaylistStore`): AC-14, AC-15, AC-16
  - [ ] Refatoração sem mudança de comportamento (`PlayerCore`, `Deck`, `PlayerEnv`): AC-17
  - [ ] Base dos testes (deck falso, relógio virtual, checador) e testes da troca e do fade: AC-1 a AC-9
  - [ ] Testes do avanço, da repetição, da velocidade e da contagem; bugs achados com `@Ignore`: AC-10 a AC-13, AC-18
- [ ] Verify it no celular: `/check verify mais testes automatizados`
  - Roteiro: o roteiro curto do passo 10 do `## Build plan` do spec, antes do push da refatoração.

### 16. Próxima durante o crossfade sem corte seco · in-progress
from spec 0001. Apertar "próxima" ou "anterior" durante um crossfade cortava seco a música que ainda estava saindo, porque `switchTo()` parava o deck inativo sem fade (só o seek tinha a saída rápida). Corrigido antes da funcionalidade 15: o teste desse caso entra lá já sem `@Ignore`.
**Done when:** no celular a música que sai some em fade, e o teste desse caso, escrito na funcionalidade 15, passa.
code in `player/PlayerEngine.kt`
- [x] Fix it: `/debug próxima durante o crossfade`
- [ ] Verify it no celular: `/check verify próxima durante o crossfade`
  - Roteiro (com fade de 8 s ou mais): no meio do crossfade, próxima, anterior e tocar outra da lista (a que sai some em fade, sem corte); próxima várias vezes seguidas (só a última pedida entra); próxima e logo pausar (nada volta a tocar sozinho) ou parar; arrastar a barra de tempo no meio do crossfade; próxima para uma música que não abre (a atual continua); e *Seguir lista* passando sozinho.

## Slice 8: Faixa alterada e fades

### 17. Exportar a faixa alterada · done
Salvar a música inteira como música nova (M4A) com o tom e a velocidade escolhidos e, opcionalmente, com o click, sem tocar no original.
**Done when:** a faixa exportada soa igual ao que o app toca com os mesmos ajustes, do começo ao fim, e exportar com música tocando não engasga o som.
code in `trim/SongEffects.kt`, `trim/`, `ui/AdvancedScreen.kt`
- [x] Build it: `/develop exportar a faixa alterada`
- [x] Verify it no celular: `/check verify exportar a faixa alterada`
  - Roteiro: exportar um MP3 e um M4A só com o tom, só com a velocidade e com os dois; conferir o começo e o fim (nada cortado), a duração e o nome; com o click, conferir que ele cai nas batidas do começo ao fim e a saída num lado só; uma música em mono; cancelar no meio; exportar com outra música tocando (sem engasgo); adicionar à lista pelo aviso; o tempo que leva numa música de 5 min e, se possível, um Android 8 ou 9 (permissão para gravar). Os erros saem no logcat (`Trimmer`).

### 18. Editar o BPM · done
Digitar o BPM certo depois da análise automática, inclusive numa música *Sem pulso claro*.
**Done when:** o BPM digitado fica salvo para a música e o click e a contagem passam a segui-lo na hora.
code in `analysis/SongAnalysis.kt`, `ui/AdvancedScreen.kt`
- [x] Build it: `/develop editar o BPM`
- [x] Verify it no celular: `/check verify editar o BPM`
  - Roteiro: digitar com vírgula e sem, um valor fora dos limites (não salva), mudar com o click tocando, uma música *Sem pulso claro*, fechar e abrir o app (continua salvo) e *Detectar de novo* (volta ao automático).

### 19. Escolher onde há fade · done
Ligar ou desligar, nas configurações, o *Fade ao pausar* e o *Fade ao avançar*, um independente do outro.
**Done when:** cada combinação vale na hora, sem estalo com o fade desligado, e *Seguir lista* passa para a próxima em todas elas.
code in `player/PlayerEngine.kt`, `ui/PlayerPanel.kt`
- [x] Build it: `/develop escolher onde há fade`
- [x] Verify it no celular: `/check verify escolher onde há fade`
  - Roteiro: nas quatro combinações, pausar, voltar a tocar, próxima, anterior e tocar outra da lista (sem estalo quando desligado); pausar sem fade no meio de um crossfade (as duas param); *Seguir lista* sem fade até a troca automática, também com a tela apagada (a pausa entre as músicas é aceitável?); a barra de tempo e *Parar* como antes; fechar e abrir o app (continua salvo).

## Slice 9: Compartilhar

### 20. Compartilhar músicas · in-progress
Selecionar uma ou várias músicas, na aba *Músicas* ou numa lista, e enviar os arquivos por outro app do celular.
**Done when:** uma e várias músicas chegam inteiras pelo WhatsApp e por outro app, e compartilhar com música tocando não atrapalha o som.
code in `ui/ShareUi.kt`, `ui/Screens.kt`
- [x] Build it: `/develop compartilhar músicas`
- [ ] Verify it no celular: `/check verify compartilhar músicas`
  - Roteiro: compartilhar uma e várias músicas (MP3 e M4A juntos) pela aba *Músicas* e por uma lista, abrindo o arquivo recebido; marcar músicas de duas buscas diferentes; *Marcar todas* com e sem busca; cancelar a tela de apps (a seleção continua); sair da seleção pelo ✕ e pelo voltar; numa lista, uma música repetida (vai uma vez só) e uma apagada do celular (fica de fora, com aviso); todas as músicas de uma vez (no máximo um aviso, sem fechar o app); e tudo isso com música tocando. Os erros saem no logcat (`Share`).

## Slice 10: Equalizador

### 21. Equalizador · in-progress
Uma aba própria, *Equalizador*, ao lado de *Avançado*, para escolher um preset pronto ou ajustar o som ao gosto e guardar o resultado. É a próxima a construir, antes do `/develop` da 15.
**Done when:** escolher um preset e mexer nos ajustes tocando muda o som na hora, sem corte, estalo, volume saltando nem distorção; o som não muda de um deck para o outro no crossfade; os ajustes continuam salvos depois de fechar o app; e desligado o som é igual ao de hoje.
spec [0002](../specs/0002-equalizador/index.md)
code in `player/EqRules.kt`, `player/EqProcessor.kt`, `player/Equalizer.kt`, `ui/EqualizerScreen.kt`
- [x] Design it (spec): `/architect equalizador`
- [x] Build it: `/develop equalizador`
  - [x] Som certo no PC (`EqRules`, `EqProcessor`) e testes: AC-1 a AC-5
  - [x] Ajuste salvo e filtros nos dois decks, com o click de fora: AC-3, AC-6, AC-9, AC-13, AC-14
  - [x] Aba *Equalizador* com presets prontos e sliders, e ícone no painel: AC-7, AC-8, AC-9, AC-12, AC-13, AC-15
  - [x] Presets seus: salvar, atualizar, renomear e excluir: AC-10, AC-11, AC-14
  - [x] Exportar com o equalizador: AC-16
- [ ] Verify it no celular: `/check verify equalizador`
  - Roteiro: o que está no fim do `## Build plan` do spec.

## Deferred
Fora desta passada, guardados para o plano continuar honesto.
- **Separar instrumentos**: modelos de IA de 80 a 300 MB e minutos por música no celular; o APK passaria de centenas de MB · needs a decision
- **Cifras e letras automáticas**: precisão baixa sem IA pesada, e erro ao vivo atrapalha · needs a decision

## Legend

**The decision box.** Toda funcionalidade tem uma só, a tarefa cujo nome termina em `(spec)`. As que foram feitas antes do scope não têm: foram construídas direto.

**Feature lifecycle**: o scope muda conforme a funcionalidade anda:

| State | Set by | The feature shows |
|---|---|---|
| `planned` · needs a decision | `/scope` | uma caixa: `Design it (spec): /architect <feature>` |
| `in-progress` (designed) | **`/architect` ao gravar o spec** | `Design it` marcado; spec ligado; `Build it: /develop <feature>` com 2 a 5 marcos; `Verify it` |
| `in-progress` (building) | `/develop` | os marcos vão sendo marcados; caminho do código preenchido |
| `in-progress` (built, não testado) | `/develop` | `Build it` marcado; falta o `Verify it` no celular |
| `done` | **você, quando decidir**; `/sync` confere | no Alpha, o ponto sugerido é depois do `/check verify` no celular |

- **Next step** = a primeira caixa não marcada.
- **needs a decision** = rodar `/architect` antes; senão direto para `/develop`.
- **Verify it no celular**: o `/check verify` aqui é você seguindo o roteiro no aparelho e contando o resultado; o que falhar vai para `/debug`.
- **Status** `planned` → `in-progress` → `done`, mais `existing` (anterior ao scope, já usado no culto) e `dropped` (fora do plano, mantido no histórico).
- **Workflow tier tag** ao lado do título (ex.: `· Beta`) muda o rigor só daquela funcionalidade; sem tag, vale o padrão do projeto (Alpha).
- **Pointer line** (`spec <n> · code in <path>`): o spec ligado pelo `/architect`, o código pelo `/develop`. Caminhos de código relativos a `app/src/main/java/com/nico/padplayer/`.
