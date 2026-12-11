# Verify: Equalizador · spec 0002 · updated 2026-12-11
_Passos tirados dos critérios de aceite da spec 0002. O `/check verify` segue estes passos no celular; o `/test` trava os que dão para automatizar._

Prepare: instale o APK novo, tenha uma música MP3 alta (gravada perto do máximo), um M4A baixado, uma música mono,
uma música com BPM detectado e fone ou caixa ligados.

## UI / manual

Som
- [ ] Tocando, ligue o equalizador em *Rock* e troque entre os presets → o som muda em até 1 s, sem corte nem estalo → AC-1
- [ ] Tocando, arraste devagar e depois rápido um slider de grave → o som acompanha (com atraso), sem estalo → AC-1
- [ ] Ligue e desligue o equalizador 10 vezes seguidas, tocando → nenhum estalo, nenhum salto de volume → AC-1
- [ ] Com tudo em 0 (*Normal*) ligado e depois desligado, compare com o som de antes da atualização → igual → AC-2
- [ ] Com *Mais grave*, deixe passar de música no crossfade (*Seguir lista*) → o grave e o volume não mudam na passagem → AC-3
- [ ] Com *Mais grave*, avance na barra de tempo, use a repetição de trecho e *Repetir música* → timbre igual → AC-3
- [ ] Mude de preset, espere 5 s com a música tocando e só então passe para a próxima → a nova já entra no ajuste novo → AC-3
- [ ] Ponha todas as faixas em +12 com a música alta → não distorce; a aba mostra cerca de −19 dB → AC-4
- [ ] Com um reforço no grave, mude o tom e depois a velocidade tocando → sem estalo → AC-5
- [ ] Ligue o click numa música com BPM, alterne *Mais grave* e *Mais agudo* → o click não muda de timbre nem de volume e continua na batida → AC-6
- [ ] Com a contagem ligada e *Mais grave* → a contagem soa como antes → AC-6
- [ ] Toque o M4A e a música mono com *Rock* → mesmo comportamento do MP3 → AC-1, AC-3

Presets e ajuste
- [ ] Veja a fila de chips → *Normal*, os seus (mais antigo primeiro) e depois *Mais grave*, *Mais agudo*, *Grave e agudo*, *Rock*, *Pop*, *Acústico*, *Eletrônico* → AC-7
- [ ] Toque num slider sem arrastar → só escolhe a faixa, o valor não muda; − e + mudam de 1 em 1, de −12 a +12 → AC-8
- [ ] Arraste um slider a partir de longe da bolinha → o valor anda a partir do atual, não pula para o dedo, e a tela não rola → AC-8
- [ ] Com *Rock*, mexa numa faixa → aparece "Alterado", o chip *Rock* continua marcado; feche e abra o app → o ajuste continua → AC-9, AC-14
- [ ] *Salvar como* com nome vazio, com 31 letras e com "rock" → não aceita; com o nome de um preset seu → pede para substituir → AC-10
- [ ] Com um preset seu alterado, toque *Atualizar* → "Alterado" some e o preset guarda o ajuste → AC-10
- [ ] No menu ⋮, renomeie (só as maiúsculas também funciona) e exclua o preset em uso → o som não muda, aparece "Ajuste sem nome" → AC-11
- [ ] Com um ajuste alterado, escolha outro preset → aparece *Desfazer*, que volta ao ajuste anterior; ligar e desligar não o tiram; mexer numa faixa tira → AC-12
- [ ] Com o equalizador desligado, troque de preset e mexa nas faixas → o som não muda até ligar; a tela fica apagada com "Desligado: o som só muda ao ligar" → AC-13
- [ ] Ligue, escolha um preset seu, feche o app pela lista de recentes e abra de novo → ligado, mesmas faixas, mesmo preset e os seus presets → AC-14

Resto do app
- [ ] Num celular de 360 dp com a fonte padrão → 4 abas, "Equalizador" escrito inteiro → AC-15
- [ ] Abra o painel do player → o ícone do equalizador aparece só com ele ligado → AC-15
- [ ] Na exportação, com o equalizador ligado e fora do plano → aparece *Incluir o equalizador*, desmarcado; marque só ele (sem tom nem velocidade) e exporte → o arquivo soa como no app e o nome termina em "EQ" → AC-16
- [ ] Desligue o equalizador → a opção some da exportação → AC-16
- [ ] Deixe tocando com *Rock* e a tela apagada por 10 min → sem falhas no som → AC-1

Origem de cada valor (Value sourcing)
- [ ] Ganhos alvo: desligue com *Mais grave* escolhido → os dois decks voltam ao som plano, não ao último preset → ganhos alvo
- [ ] Taxa e canais: toque um arquivo de 44,1 kHz e passe para um de 48 kHz → mesmo volume e timbre → taxa e canais
- [ ] Redução: compare o "Volume geral" da aba com o que se ouve ao ligar *Mais grave* → a música fica mais baixa na medida mostrada → redução de volume
- [ ] "Volume geral" com tudo em 0 → escondido; desligado com reforço → aparece apagado, com uma casa decimal → texto do volume geral
- [ ] "Alterado" com ganhos iguais ao preset (mexa e volte ao valor) → "Alterado" some → "Alterado"
- [ ] *Atualizar* com um preset pronto alterado → não aparece → *Atualizar*
- [ ] *Desfazer* depois de fechar e abrir o app → não aparece (fica só na memória) → *Desfazer*
- [ ] Faixa escolhida: gire a tela ou troque de aba e volte → − e + continuam na mesma faixa; ao abrir o app, começam em 1 kHz → faixa escolhida
- [ ] Renomeie um preset seu em uso → ele continua escolhido (o id não muda) → id do preset
- [ ] Nome "  Rock  " e "MEU" quando já existe "meu" → recusado como pronto e como repetido → nome repetido ou reservado
- [ ] Exportação: abra o diálogo do nome, mude o preset na aba Equalizador e então confirme → o arquivo sai com o preset do momento da confirmação → ganhos do arquivo
- [ ] Nome da exportação com tom e equalizador → "Música (Tom +2, EQ)" → nome e resumo

## Commands
- [ ] `./gradlew testDebugUnitTest` → passa, com `EqRulesTest`, `EqProcessorTest`, `EqualizerTest` e `SongEffectsTest` → AC-1 a AC-7, AC-9 a AC-14, AC-16
- [ ] `./gradlew assembleRelease` → APK gerado com R8 → todos

## Acceptance-criteria coverage
- AC-1: sem corte ao trocar e arrastar, ligar e desligar, M4A e mono, tela apagada; `EqProcessorTest` (sem estalo, 6 dB)
- AC-2: *Normal* e desligado iguais a antes; `EqProcessorTest` (mesmos bytes)
- AC-3: crossfade, avanço, loop, *Repetir música*, trocar e esperar; `EqProcessorTest` (deck parado, 44,1 e 48 kHz)
- AC-4: tudo em +12 numa música alta; `EqRulesTest` e `EqProcessorTest` (nenhum tom passa do limite)
- AC-5: tom e velocidade tocando; `EqProcessorTest` (flush interno)
- AC-6: click e contagem; `EqProcessorTest` e `SongEffectsTest` (click igual)
- AC-7: ordem dos chips; `EqRulesTest`
- AC-8: toque, arraste relativo, − e +
- AC-9: "Alterado"; `EqualizerTest`
- AC-10: nomes e substituir, *Atualizar*; `EqRulesTest`, `EqualizerTest`
- AC-11: renomear e excluir em uso; `EqualizerTest`
- AC-12: *Desfazer*; `EqualizerTest`
- AC-13: desligado só prepara; `EqualizerTest`
- AC-14: fechar e abrir; `EqRulesTest` (dados ruins)
- AC-15: abas em 360 dp, ícone no painel
- AC-16: exportar com o equalizador; `SongEffectsTest`
