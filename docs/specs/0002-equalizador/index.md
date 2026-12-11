# 0002. Equalizador com filtros próprios em cada deck

**Date**: 2026-12-11
**Status**: In Progress

## Summary

O app ganha uma aba *Equalizador* com 10 faixas, presets prontos e presets seus, salvos com nome. O ajuste é um só para o app todo e volta como estava ao abrir. A equalização é feita por filtros do próprio app, no mesmo caminho do click, e não pelo equalizador do Android: assim o som é igual em qualquer celular e nos dois players. Quando uma faixa é reforçada, o volume geral desce o bastante para não distorcer.

## Requirements

**User stories**:
- Como quem toca no louvor, quero escolher um preset com um toque para o som combinar com a música ou com a caixa.
- Como quem toca no louvor, quero ajustar 10 faixas e salvar com um nome, para usar de novo no próximo culto.
- Como quem toca ao vivo, quero que mexer no equalizador nunca cause corte, estalo ou distorção.

**Acceptance criteria**:

Som
- **AC-1**: Com o equalizador ligado, escolher um preset ou mexer num slider tocando muda o som em até 1 s, sem corte nem estalo. A passagem do som antigo para o novo leva 0,2 s.
- **AC-2**: Desligado, ou ligado com tudo em 0, o som que sai do equalizador é idêntico ao que entrou, amostra por amostra (depois que a passagem de saída termina).
- **AC-3**: No crossfade, no avanço, na repetição de trecho e em *Repetir música*, o timbre e o volume do equalizador não mudam de um deck para o outro, mesmo que um deles estivesse parado enquanto você mexia nas faixas.
- **AC-4**: Com qualquer combinação de faixas, o volume geral desce pelo maior reforço da curva somada: um tom puro no volume máximo, em qualquer frequência, sai sem passar do limite. A aba mostra quanto desceu.
- **AC-5**: Mudar o tom ou a velocidade com o equalizador ligado não estala.
- **AC-6**: O click e a contagem não mudam de timbre nem de volume com o equalizador, e o click continua caindo nas batidas.

Presets e ajuste
- **AC-7**: A fila de chips mostra *Normal*, os seus presets (do mais antigo ao mais novo) e depois os prontos: *Mais grave*, *Mais agudo*, *Grave e agudo*, *Rock*, *Pop*, *Acústico*, *Eletrônico*.
- **AC-8**: Cada faixa vai de −12 a +12 dB, de 1 em 1, arrastando o slider ou pelos botões − e + da faixa escolhida. Tocar no slider sem arrastar só escolhe a faixa, sem mudar o valor.
- **AC-9**: Mexer numa faixa nunca altera o preset: aparece "Alterado", e o ajuste fica guardado mesmo sem salvar.
- **AC-10**: *Salvar como* cria um preset seu. Nome igual ao de um preset seu pede confirmação para substituir; nome de preset pronto, vazio ou com mais de 30 letras não é aceito. Com um preset seu alterado, *Atualizar* grava nele.
- **AC-11**: Presets seus podem ser renomeados e excluídos (com confirmação). Excluir o que está em uso não muda o som: a curva fica como ajuste sem nome.
- **AC-12**: Trocar de preset com um ajuste não salvo muda na hora e mostra *Desfazer*, que volta ao ajuste anterior. Ele some ao mexer numa faixa do equalizador, escolher outro preset com o ajuste atual já salvo, salvar, atualizar ou excluir; ligar, desligar e renomear não mexem nele.
- **AC-13**: Com o equalizador desligado, escolher preset e mexer nas faixas só prepara o ajuste; o som só muda ao ligar.
- **AC-14**: Fechar e abrir o app mantém ligado ou desligado, as faixas, o preset de origem e os seus presets. Dados ilegíveis nunca impedem o app de abrir, e o texto original dos presets fica guardado.

Resto do app
- **AC-15**: São 4 abas fixas, com *Equalizador* escrito inteiro num celular de 360 dp de largura, na fonte padrão do sistema. O painel aberto do player mostra um ícone só enquanto o equalizador está ligado.
- **AC-16**: Na exportação, *Incluir o equalizador* aparece quando ele está ligado e fora do plano, começa desligado em cada música e, marcado, o arquivo soa como no app. Só com ele marcado (sem tom nem velocidade) já é possível exportar.

**Fora do escopo**: ajuste por música, limitador, equalizar a contagem, a prévia e o resultado de *Cortar música*, e enviar presets para outro celular.

## Decision

**Chosen option**: Option 1: Filtros próprios num `AudioProcessor`

Um `EqProcessor` em cada deck, antes do `ClickProcessor`, lê a mesma curva global do objeto `Equalizer`; a exportação usa o mesmo processador com a curva fixa.

Os motivos da escolha e as outras opções estão em [rationale.md](rationale.md).

## Feature design

**Estrutura**:
- `player/EqRules.kt`: regras puras, sem Android. Frequências, limites, presets prontos, validação de nome, coeficientes, resposta da curva, redução de volume e o JSON dos presets.
- `player/EqProcessor.kt`: `BaseAudioProcessor` com construtor `EqProcessor(fixed: List<Int>? = null)`; com `fixed`, ignora o `Equalizer`.
- `player/Equalizer.kt`: `object` com o estado em `StateFlow`, as ações e a gravação.
- `ui/EqualizerScreen.kt`: a aba.
- Mudam: `ClickRenderersFactory` e `ClickSink` (recebem também o `EqProcessor`; ordem `arrayOf(eq, click)`; `flush()` e `reset()` do sink chamam `eq.discontinuity()` antes do `super`), `PlayerEngine` (cria um `EqProcessor` por deck), `SongEffects`, `TrimRules` (`exportName`, `exportChanges`), `AdvancedScreen` (exportar), `PlayerPanel` (ícone), `MainActivity` (aba), `PlayerApp` (`Equalizer.init(this)` depois de `Click.init()` e antes de `PlayerEngine.init`).

**Data model sketch** (`SharedPreferences` `eq_settings`):

| Entidade | Chave ou campo | Tipo e regra |
|---|---|---|
| Ajuste atual (um) | `enabled` | Boolean, padrão `false` |
| | `gains` | String com 10 inteiros separados por vírgula, de −12 a 12; padrão tudo 0 |
| | `preset` | String com o id do preset de origem; `""` é "Ajuste sem nome"; chave ausente é `normal` |
| Presets seus | `presets` | String JSON: `[{"id","name","gains":[10]}]`, na ordem de criação |
| Cópia de segurança | `presets_danificado` | texto original de `presets`, só quando algo nele não pôde ser lido; fica a primeira cópia, nunca sobrescrita |

Preset pronto: `id`, `name` e `gains` fixos no código, nunca gravados. O ajuste atual aponta para no máximo um preset. Na leitura, cada campo ilegível volta ao seu padrão sem afetar os outros; um `preset` que não existe mais vira `""`.

**Frequências**: 31, 62, 125, 250, 500, 1000, 2000, 4000, 8000 e 16000 Hz.

**Presets prontos** (ponto de partida; conferir de ouvido no celular):

| id | Nome | 31 | 62 | 125 | 250 | 500 | 1k | 2k | 4k | 8k | 16k |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `normal` | Normal | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| `bass` | Mais grave | 5 | 5 | 4 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| `treble` | Mais agudo | 0 | 0 | 0 | 0 | 0 | 1 | 2 | 4 | 5 | 5 |
| `v` | Grave e agudo | 5 | 4 | 2 | 0 | −2 | −2 | 0 | 2 | 4 | 5 |
| `rock` | Rock | 4 | 3 | 2 | 0 | −1 | −1 | 1 | 2 | 3 | 3 |
| `pop` | Pop | −1 | 0 | 1 | 2 | 3 | 3 | 2 | 1 | 0 | −1 |
| `acoustic` | Acústico | 3 | 3 | 2 | 1 | 1 | 0 | 1 | 2 | 2 | 1 |
| `electronic` | Eletrônico | 4 | 4 | 2 | 0 | −2 | 0 | 1 | 2 | 3 | 4 |

**O filtro** (`EqProcessor`):
- Um filtro de pico (fórmulas do Audio EQ Cookbook, `Q = 1,41`, cerca de uma oitava) por faixa e por canal, em série, em `Double` e na forma direta I (guarda as 2 últimas entradas e saídas de cada filtro). Faixa com frequência acima de 45% da taxa de amostragem é ignorada.
- Aceita só PCM de 16 bits, mono ou estéreo; outro formato passa direto (`NOT_SET`), como no `ClickProcessor`. A saída tem o mesmo formato da entrada.
- Fica sempre na cadeia, mesmo desligado: o Media3 só reavalia quem está ativo ao configurar, e ligar tocando exigiria recomeçar o som.
- **Alvo**: uma curva imutável com os 10 ganhos e a redução de volume, calculada na thread principal a cada mudança e publicada numa única referência `@Volatile`. Desligado, a referência aponta para a curva plana, criada uma vez só. O processador a lê a cada pedaço de áudio.
- **Redução de volume**: se o pico passa de 0, `−(pico + 0,5 dB)`; senão, exatamente 0. O pico é o maior valor da resposta somada dos 10 filtros, de 20 Hz à metade da taxa, a cada 1/12 de oitava e no centro de cada faixa, calculado a 44100 e a 48000 Hz, ficando o maior dos dois. Assim o volume é igual nos dois decks com arquivos de taxas diferentes. A folga de 0,5 dB cobre o meio da passagem: numa simulação com 6000 pares de curvas, o pico passou até 0,33 dB da linha reta.
- **Início**: na primeira configuração, com `fixed` e depois de `discontinuity()`, começa direto no alvo, com a memória zerada e sem passagem; se o alvo é plano, já copiando o som.
- **Passagem**: ganhos e redução vão do valor atual ao alvo em linha reta (em dB) em 200 ms, com coeficientes refeitos a cada 32 amostras. Alvo novo no meio recomeça do ponto em que está.
- **Plano**: ao chegar em tudo 0, filtra por mais 300 ms (a memória dos filtros se esvazia) e só então passa a copiar o som e zera a memória.
- **Música nova ou avanço**: o `flush()` do sink chama `discontinuity()`. Sem isso, um deck que ficou parado começaria a música com os ganhos antigos.
- **Flush interno** (tom ou velocidade mudando tocando): não passa pelo `flush()` do sink, e o `onFlush` mantém a memória e a passagem em andamento. Só recomeça do alvo se a taxa ou os canais mudaram, ou no `onReset`.
- A saída é arredondada e limitada à faixa de 16 bits, nunca dá a volta.

**State transitions** (o que a aba mostra; calculado, não gravado):
- `preset` existe e os ganhos são iguais: nome do preset.
- `preset` existe e os ganhos diferem: nome e "Alterado".
- `preset` vazio: "Ajuste sem nome".
- O chip do preset de origem continua marcado com "Alterado"; com "Ajuste sem nome", nenhum fica marcado.
- "Não salvo", para o *Desfazer*, é "Alterado" ou "Ajuste sem nome".

**API surface** (`Equalizer`, chamado na thread principal; tudo local, sem autenticação):

| Ação | Entradas | Resultado | Recusa |
|---|---|---|---|
| `init(context)` | contexto | carrega `eq_settings` | dado ilegível vira o padrão |
| `setEnabled(on)` | Boolean | grava e aplica | nenhuma |
| `setGain(band, db)` | 0 a 9; Int | ajusta, grava e limpa o *Desfazer* | faixa inválida ignorada; `db` limitado a ±12 |
| `select(id)` | id do preset | copia os ganhos e grava; guarda o anterior se não estava salvo | id desconhecido ignorado |
| `undo()` | nenhuma | volta ganhos e preset anteriores | nada guardado: ignora |
| `saveAs(name, replace)` | String, Boolean | cria ou substitui (mesmo id) e seleciona | `INVALID`, `RESERVED`, `EXISTS` (sem `replace`) |
| `update()` | nenhuma | grava os ganhos no preset seu em uso | preset pronto ou vazio: ignora |
| `rename(id, name)` | id, String | muda só o nome | `INVALID`, `RESERVED`, `EXISTS` (sem opção de substituir; não vale contra ele mesmo, então dá para mudar só as maiúsculas) |
| `delete(id)` | id | remove; se estava em uso, `preset` fica vazio | preset pronto: ignora |

Estado exposto: `state: StateFlow<EqState>` com `enabled`, `gains`, `reductionDb`, `presetId`, `custom` (presets seus) e `canUndo`; e `curve`, a referência lida pelos decks.

**Value sourcing**:

| Ação | Valor mostrado ou produzido | Origem |
|---|---|---|
| som em cada deck | ganhos alvo | `Equalizer.state`: `gains` se `enabled`, senão tudo 0 |
| som em cada deck | taxa e canais | `inputAudioFormat` do processador |
| som em cada deck | redução de volume | `EqRules`, a partir dos ganhos, publicada junto com eles |
| aba | "Volume geral: −X dB para não distorcer" | `reductionDb`, o mesmo número usado no som; escondido quando é 0; uma casa decimal; com o equalizador desligado, aparece apagado |
| aba | "Alterado" | ganhos atuais diferentes dos do preset |
| aba | *Atualizar* | preset seu em uso e "Alterado" |
| aba | *Desfazer* | ajuste anterior guardado só na memória por `select()` quando o atual estava alterado ou sem nome |
| aba | faixa escolhida para − e + | estado da tela (`rememberSaveable`), começa em 1 kHz |
| presets | id de um preset novo | `UUID.randomUUID()`; nunca muda |
| presets | nome repetido ou reservado | nome sem espaços nas pontas, comparado sem diferenciar maiúsculas com os seus e os prontos; o limite de 30 conta caracteres (code points) depois de tirar os espaços |
| exportação | ganhos e redução do arquivo | a curva do momento em que o nome é confirmado no diálogo |
| exportação | opção visível | `enabled` e algum ganho diferente de 0; se deixar de valer, a opção conta como desmarcada |
| exportação | nome e resumo | `exportName` e `exportChanges` ganham `eq: Boolean`, que acrescenta "EQ" no fim |
| painel | ícone | `Equalizer.state.enabled`; `Icons.Default.Equalizer`, só informativo, com a descrição "Equalizador ligado" |

**Tela** (o visual da aba *Avançado*: `Surface`, chips, `SwitchRow` e cores do tema):
1. Chave *Equalizador*.
2. Chips dos presets, numa linha que rola para o lado.
3. Nome do ajuste, "Alterado" e o menu ⋮ (*Renomear*, *Excluir*) quando é um preset seu.
4. Dez sliders verticais lado a lado, com a linha do 0 marcada e a frequência embaixo. Ocupam a altura que sobra, no mínimo 160 dp; se não couber, a aba rola e o arraste na área dos sliders não rola a tela.
5. A faixa escolhida com − e + (48 dp) e o valor, ex.: "62 Hz, +4 dB".
6. "Volume geral" e os botões *Desfazer*, *Atualizar* e *Salvar como*.
- Abas: as 4 usam o `Tab` de conteúdo livre, com texto de 12 sp, uma linha, sem quebra e margem lateral de 4 dp. O `Tab` padrão deixa só 58 dp para o texto em 360 dp.
- O arraste é relativo: conta a partir do valor atual, e o slider não pula para o dedo.
- Com o equalizador desligado, tudo continua ajustável, com cores apagadas e o texto "Desligado: o som só muda ao ligar".
- Acessibilidade: cada slider informa frequência, valor e faixa permitida, e aceita ajuste pelo TalkBack.

**Key invariants**:
- O `EqProcessor` consome toda a entrada e devolve o mesmo número de amostras na mesma chamada: é o que mantém o click na batida.
- Nenhuma exceção sai do processador; ele não aloca memória a cada pedaço de áudio, além do buffer de saída.
- Os dois decks leem a mesma referência; não há equalização por deck.
- Ganhos sempre com 10 valores, de −12 a 12; nomes únicos.
- Um item ilegível em `presets` é pulado, os outros continuam, e o texto original vai para `presets_danificado` antes de qualquer gravação.

**Security model**: não se aplica; tudo fica no aparelho, sem dados pessoais.

**Configuration required**: nenhuma.

**Critical test scenarios**:
- Caminho feliz: um tom de 62 Hz com +6 dB nessa faixa sai 6 dB acima de um tom de 1 kHz, com diferença de até 0,5 dB, verifies **AC-1**, **AC-4**
- Transparência: plano e desligado devolvem os mesmos bytes, em mono e estéreo, verifies **AC-2**
- Distorção: tudo em +12 e cada preset pronto, tons puros no máximo de 20 Hz a 20 kHz, a 44,1 e 48 kHz, nenhum passa do limite; e a resposta a 25%, 50% e 75% da passagem entre curvas sorteadas, verifies **AC-4**
- Sem estalo: mudar de plano para +12 no meio de um tom, ligar, desligar e dar `flush` sem trocar de formato; o salto entre amostras vizinhas não passa muito do que o próprio tom dá, verifies **AC-1**, **AC-5**
- Dois decks: um processador que tocou outra música com outra curva, depois de `discontinuity()`, dá a mesma saída de um novo, desde a primeira amostra; a 44,1 e 48 kHz, um tom de 1 kHz sai no mesmo nível (até 0,2 dB), verifies **AC-3**
- Click: música sintética com marcas de tempo passa pela cadeia equalizador e click durante uma passagem; a saída menos a música só equalizada dá o mesmo click, nas mesmas amostras, que sem o equalizador (com níveis que não chegam ao limite), verifies **AC-6**
- Início: processador novo e com `fixed` já sai na curva, sem passagem; plano, já sai copiando, verifies **AC-2**, **AC-16**
- Dados: JSON quebrado, `gains` ruim com `enabled` bom, segunda corrupção (a primeira cópia fica), item com 9 valores e preset de origem que não existe mais, verifies **AC-14**
- Nomes: vazio, 31 letras, "rock", repetido com outra caixa, verifies **AC-10**
- Exportação: `SongEffects` com equalizador dá o mesmo som do processador sozinho, e o click sai igual, verifies **AC-16**
- Autorização: não se aplica.

## Build plan

Ordem de Skateboard: primeiro o som certo e testado no PC, depois uma aba já usável com os presets prontos, e então os presets seus e a exportação.

1. `EqRules` (frequências, presets prontos, coeficientes, resposta, redução de volume) e testes, satisfies **AC-4**, **AC-7**
2. `EqProcessor` (filtros, início, passagem, plano, flush, `discontinuity()`) e testes, satisfies **AC-1**, **AC-2**, **AC-3**, **AC-4**, **AC-5**
3. `Equalizer` com ligado, ganhos e preset salvos em `eq_settings`, e `Equalizer.init` no `PlayerApp`, satisfies **AC-9**, **AC-13**, **AC-14**
4. Pôr o `EqProcessor` em cada deck, antes do click, com o sink avisando `discontinuity()` e o teste da cadeia, satisfies **AC-3**, **AC-6**
5. Quarta aba e `EqualizerScreen` com chave, chips, sliders, − e +, "Alterado", volume geral e *Desfazer*, satisfies **AC-7**, **AC-8**, **AC-9**, **AC-12**, **AC-13**, **AC-15**
6. Presets seus: salvar, substituir, atualizar, renomear, excluir, JSON e testes dos nomes e da leitura, satisfies **AC-10**, **AC-11**, **AC-14**
7. Exportação: `SongEffects`, `exportName`, `exportChanges`, a opção em `ExportCard` (com o texto "Mude o tom ou a velocidade" ajustado) e testes, satisfies **AC-16**
8. Ícone no painel aberto e a função descrita no `README.md`, satisfies **AC-15**
9. `testDebugUnitTest` e `assembleRelease` passando; depois, o roteiro no celular, satisfies **AC-1** a **AC-16**

Roteiro no celular: presets e sliders com a música tocando (sem corte nem estalo, resposta em até 1 s); ligar e desligar várias vezes seguidas; tudo em +12 numa música alta (não distorce); crossfade, avanço e repetição de trecho com *Mais grave* (timbre igual); trocar de preset, esperar e só então passar de música (a nova já entra no ajuste novo); mudar tom e velocidade com reforço no grave; click ligado e contagem; MP3 e M4A, um em mono; salvar, atualizar, renomear, excluir em uso e *Desfazer*; fechar e abrir o app; exportar com o equalizador e comparar; tela apagada por 10 min; os nomes das abas num celular pequeno; de ouvido, se cada preset pronto faz jus ao nome.

## Consequences

**Positive**:
- O mesmo som em qualquer celular, nos dois decks e no arquivo exportado.
- As regras do som e dos presets são testadas no PC.
- O caminho fica pronto para outros efeitos.

**Negative / tradeoffs**:
- A mudança é ouvida com até cerca de 1 s de atraso, por causa do buffer do player. Ao arrastar, o som vem atrás do dedo.
- Reforçar deixa a música mais baixa; ao vivo, é preciso compensar na mesa ou no volume. Com tudo em +12, o geral desce cerca de 19 dB.
- A garantia contra distorção vale para cada frequência sozinha. Em música de verdade, a soma de várias pode ainda passar do limite em picos raros, e aí a saída é cortada no limite, sem estouro.
- Um ajuste esquecido ligado vale no próximo culto; o ícone no painel é o aviso.
- Com fonte grande no sistema, o nome da aba pode não caber inteiro.
- Mais um processador na thread de áudio de cada deck, com um pouco mais de bateria.

**Neutral**:
- O equalizador é uma exceção à regra de pôr funções novas na aba *Avançado*.
- A refatoração do spec [0001](../0001-testes-motor-listas.md) vem depois e precisa levar o `EqProcessor` para o `ExoDeck`. O motor em si não ganha regra nova.

## Follow-up

- [ ] No `/sync`, registrar no CLAUDE.md o `Equalizer`, o `EqProcessor`, a ordem dos processadores, os testes novos e a exceção da aba.
- [ ] Na construção do spec 0001, incluir o `EqProcessor` na configuração do `ExoDeck`.
