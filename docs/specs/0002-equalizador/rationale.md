# 0002. Equalizador: contexto e motivos da decisão

A decisão e o que construir estão em [index.md](index.md).

## Context

O app toca ao vivo em caixas e ambientes diferentes. Hoje não há como corrigir o som dentro dele: quem toca depende da mesa, que nem sempre existe ou tem alguém operando.

O que pesa na escolha:

- **Ao vivo**: mexer no som com a música tocando não pode cortar, estalar, saltar o volume nem distorcer. Músicas prontas costumam vir gravadas perto do volume máximo, e qualquer reforço passa do limite.
- **Dois decks**: no crossfade e em cada avanço na barra de tempo, o som passa de um ExoPlayer para o outro. Se os dois não tiverem exatamente a mesma equalização, a diferença é ouvida.
- **Aparelhos variados**: Android 8.0 ou superior, de qualquer fabricante.
- **Click e exportação**: o click é somado à música dentro do player, e a exportação usa os mesmos processadores fora dele.
- **Flush no meio da música**: o Media3 1.4.1 dá `flush` em todos os processadores de áudio quando o tom ou a velocidade mudam tocando (conferido no `DefaultAudioSink`: `applyAudioProcessorPlaybackParametersAndSkipSilence` chama `setupAudioProcessors`, que chama `AudioProcessingPipeline.flush`). Um filtro que zerasse a memória ali estalaria.

## Options considered

### Option 1: Filtros próprios num `AudioProcessor`

Dez filtros do tipo pico (cada um sobe ou desce uma região do som) num processador do app, em cada deck, antes do `ClickProcessor`.

**Pros**:
- Mesma conta em qualquer celular, nos dois decks e na exportação.
- O click fica de fora só pela ordem dos processadores.
- Testável no PC, sem dependência nova.

**Cons**:
- O app passa a responder pela qualidade do som: coeficientes, transições e proteção contra distorção.
- A mudança passa pelo buffer do player, então é ouvida com 0,25 a 0,75 s de atraso.

### Option 2: `Equalizer` do Android

Um efeito do sistema ligado à sessão de áudio de cada deck.

**Pros**:
- Pouco código, e a mudança é ouvida quase na hora.

**Cons**:
- As faixas são do fabricante, em geral 5, e alguns aparelhos não têm o efeito ou falham ao criá-lo.
- Pega o click junto e não serve para a exportação.

### Option 3: `DynamicsProcessing` do Android

Efeito do sistema com número de faixas livre e limitador.

**Pros**:
- 10 faixas e limitador prontos.

**Cons**:
- Só no Android 9 ou superior, e o app vai até o 8.0.
- Pega o click junto, não exporta e varia entre aparelhos.

## Rationale

Três exigências eliminam os efeitos do Android: 10 faixas iguais em qualquer aparelho, click de fora e exportação igual ao app. O projeto já tem o caminho pronto com o `ClickProcessor`, e a conta roda nos testes do PC, o que importa num app em que o som só se confere no celular. O atraso do buffer é o preço. É o mesmo do click e das mudanças de tom, e encurtar o buffer traria risco de falha no som.

A proteção por volume em vez de limitador é previsível: o volume só muda quando você mexe, nunca no meio da música. O custo é a música ficar mais baixa com reforços fortes, e por isso a aba mostra quanto desceu.

Decisões pequenas, tomadas aqui:
- **`Equalizer` como `object` com arquivo próprio `eq_settings`**, no padrão do `Click` e do `SongSettings`. Segundo lugar: chaves em `Settings`, que misturaria uma lista de presets com preferências simples.
- **Ganhos em dB interpolados durante a passagem**, em vez de dois conjuntos de filtros em crossfade: arrastar o slider muda o alvo muitas vezes por segundo, e a interpolação parte sempre de onde está.
- **Renomear e excluir num menu ⋮** ao lado do nome, visível só com um preset seu escolhido. Segundo lugar: toque longo no chip, mais difícil de descobrir.

