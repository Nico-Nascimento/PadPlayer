# PlayerAll

App Android para tocar **músicas e pads no louvor**. O app não vem com músicas: ele encontra os
arquivos **MP3 que já estão no celular**, baixa áudio do YouTube e permite montar listas para o culto.

## Funções

- Encontra todos os MP3 do celular automaticamente (busca por nome ou pasta)
- **Listas de reprodução**: criar, renomear, excluir, reordenar e remover músicas
  - **Mudar a ordem**: segure o ícone ☰ da música, arraste e solte na posição desejada
  - **Remover**: toque no ✕ e confirme; o arquivo continua no celular
  - **Remover várias**: segure uma música (ou toque no ícone de seleção no topo), marque as outras e toque em *Remover*
- **Compartilhar músicas**: na aba *Músicas* ou dentro de uma lista, segure uma música (ou toque no ícone de seleção),
  marque as outras e toque no ícone de compartilhar: o celular mostra os apps que recebem áudio (WhatsApp, Drive,
  Bluetooth…). Vai o arquivo original, sem o tom, a velocidade nem o click escolhidos; para enviar com eles, use antes
  *Exportar faixa* (aba *Avançado*) e compartilhe a faixa nova
- As listas têm **cópia de segurança automática**: se o arquivo se corromper, o app recupera a versão anterior
- **Pausar com fade-out** e **voltar a tocar com fade-in**
- **Próximo/anterior com crossfade**: a música nova entra enquanto a atual sai, sem buraco no som
- **Avançar ou voltar na música**: arraste a bolinha da barra de tempo; ao soltar, o som passa para o
  novo ponto com um crossfade curto (indisponível enquanto a música está saindo em fade)
- Se a próxima música não abrir (arquivo apagado ou corrompido), **a atual continua tocando** e o app avisa;
  em *Seguir lista*, pula para a próxima que abrir
- **Ao terminar a música** (botão ao lado do ▶):
  - *Repetir música*: loop infinito da mesma música
  - *Seguir lista*: começa o crossfade para o próximo antes do fim
  - *Tocar 1 vez*: para no final
- **Compartilhar** (primeiro botão do player): envia o arquivo original da música atual, sem tom nem velocidade,
  para outro app (WhatsApp, Drive, Bluetooth…). A música continua tocando
- Duração do fade ajustável (0,5 s a 15 s)
- **Escolher onde há fade** (*Configurações*): ligue os dois, um só ou nenhum
  - *Fade ao pausar*: ao pausar e ao voltar a tocar
  - *Fade ao avançar*: ao começar ou trocar de música (próxima, anterior, toque na lista e *Seguir lista*).
    Desligado, em *Seguir lista* a música toca até o fim e a próxima começa em seguida, com uma pausa curtíssima
  - A barra de tempo continua com o seu crossfade curto
- **Recolher o player**: toque no nome da música (ou na alça acima dele) ou arraste para baixo, e o painel fica
  só com o nome, pequeno, e os botões anterior, tocar/pausar e próximo. Toque ou arraste para cima para abrir de novo
- **Ordem aleatória** (botão 🔀): vale para próximo/anterior e para *Seguir lista*; toca todas antes de repetir.
  Começa sempre desligada quando o app é iniciado
- Continua tocando com a tela apagada, com um **player na notificação**: capa, barra de tempo para avançar,
  ordem aleatória, anterior, tocar/pausar, próximo e o modo *Ao terminar a música*
- **Capa na notificação**: a que vem no arquivo ou, nos áudios baixados, a miniatura do vídeo
- Atende aos botões do fone e de controles Bluetooth (tocar, pausar, próximo, anterior)
- Pausa sozinho se o cabo P2/fone for desconectado (evita o som sair no alto-falante)
- Opção "Manter tela ligada"
- **Baixar áudio do YouTube** (botão ⬇ no topo, ou *Compartilhar → PlayerAll* no YouTube)
- **Cortar música** (botão ✂ no topo): salva um trecho como música nova, sem mexer no original
- **Aba Avançado**: seções da música (pular e repetir trechos), mudar o tom e a velocidade, detectar BPM e tom,
  click e contagem, e exportar a faixa alterada (veja abaixo)
- **Aba Equalizador**: 10 faixas, presets prontos e os seus, para o app todo (veja abaixo)

## Avançado

Ajustes da música que está tocando (ou da última selecionada). Ficam salvos para aquela música e valem em todas
as listas e na aba *Músicas*.

- **Seções**: marque o começo de cada parte (Intro, Verso, Refrão…) e pule para elas ao vivo
  - **Marcar**: com a música tocando, toque em *Marcar seção aqui* no começo da parte; o ponto é o do toque,
    mesmo que você demore a escolher o nome. Escolha um nome pronto ou digite outro. Nome repetido ganha número
    (*Verso 2*)
  - **Ir para uma seção**: toque nela. Tocando, o som passa para lá com um crossfade curto
  - **Repetir um trecho** (🔁): a seção se repete, com um crossfade curto de volta ao começo, até você soltar
    (ex.: instrumental durante a ministração). Se a música estiver em outro ponto, vai para o começo do trecho.
    Enquanto repete, *Seguir lista* não avança. Para soltar: *Soltar* na aba, *Soltar trecho* no player ou o 🔁
    no player recolhido; a música então segue normalmente. Trocar de música, parar ou ir para fora do trecho
    também soltam. Só dá para repetir seções de 4 s ou mais
  - **Editar** (✎): mudar o nome, ajustar o ponto em passos de 0,1 s e 1 s (ou usar a posição atual) e excluir.
    Mudar as seções solta a repetição em andamento

- **Tom**: *−* e *+* abaixam ou sobem meio tom (até 6 semitons), sem mudar a velocidade; *Voltar ao tom original*
  desfaz. Muda na hora, sem parar o som. Com o tom mudado, o painel do player mostra, por exemplo, *Tom +2*.
  Até 3 semitons o som continua natural; acima disso pode ficar artificial
- **Velocidade**: de 50% a 150%, em passos de 5%, sem mudar o tom; atalhos 75%, 90%, *Normal* e 110%. Útil sobretudo
  no ensaio. Muda na hora e fica salva para a música, como o tom; o painel do player mostra, por exemplo, *Vel. 90%*.
  Entre 75% e 125% o som continua natural. O fade continua com a duração escolhida, em qualquer velocidade
- **BPM e tom**: *Detectar BPM e tom* analisa o arquivo no próprio celular (sem internet), em alguns segundos;
  pode usar com música tocando. Mostra o BPM e o tom (cifra e por extenso, ex.: *G — Sol maior*). Com a velocidade
  mudada, mostra também o BPM ouvido (*A 90%: 108*); com o tom mudado, o tom ouvido (*Tocando +2: A*).
  O BPM às vezes vem o dobro ou a metade do certo: corrija com *÷2* e *×2*, ou toque em
  *Editar BPM* e digite o valor certo (aceita decimais, ex.: *72,5*); o click e a contagem seguem o BPM digitado, e
  *Detectar de novo* volta ao automático. Pads e músicas sem batida ficam *Sem pulso claro*, e o BPM também pode
  ser digitado (as batidas do click contam então a partir do início da música). Quando o tom fica quase empatado (em geral com o relativo, ex.: *G* e *Em*), aparece
  *Ou Em? Usar* para trocar. O tom pode errar em músicas que mudam de tom. Analisa até os primeiros 10 minutos
- **Click e contagem** (precisa do BPM detectado da música; o click e a contagem começam desligados sempre que o
  app abre, para nunca saírem sem querer na mesa de som do próximo culto):
  - **Click durante a música**: um click curto em cada batida, junto com a música. Acompanha o avanço, a
    repetição de trecho e a velocidade, e entra e sai junto com os fades. No crossfade, as duas músicas
    soam com o seu click. O painel do player mostra *Click* enquanto ele está ligado
  - **Contagem antes de começar**: ao tocar uma música do início com nada tocando, toca 2, 3, 4, 6 ou 8 clicks
    (o primeiro mais agudo) e a música entra, sem fade, na batida seguinte. No "seguir lista", no avanço dentro
    da música e por cima de outra música não há contagem. Tocar ▶ de novo durante a contagem desiste
  - **Volume do click** e **Saída**: *Junto com a música* (os dois lados) ou *Click na esquerda* / *na direita*:
    com o click ligado, ele sai só de um lado e a música, em mono, só do outro. Com um cabo P2 estéreo para dois
    P10, um lado vai para o fone do baterista e o outro para a mesa
  - **Ajuste nesta música**: se o click soar adiantado ou atrasado, *−20 ms*, *−5 ms*, *+5 ms* e *+20 ms*; se cair
    entre as batidas, *Meia batida*. Músicas analisadas antes do click precisam de *Detectar de novo*. Em
    músicas gravadas sem click (ao vivo), o andamento varia e o click pode se afastar das batidas
- **Exportar faixa**: salva a música inteira como uma música nova (M4A) em `Music/PlayerAll`, com o tom e a velocidade
  escolhidos e, se quiser, com o click gravado junto (*Incluir o click*, no volume e na saída escolhidos; começa
  sempre desligado) e com o equalizador (*Incluir o equalizador*, quando ele está ligado; também começa desligado e
  basta sozinho para exportar). O nome sugerido diz o que mudou, ex.: *Música (Tom +2, Vel. 90%, EQ)*. O original não muda, e a
  faixa nova começa sem seções nem BPM. Pode ser feito com música tocando; no fim, dá para adicioná-la a uma lista

## Equalizador

Aba própria, ao lado de *Avançado*. Um ajuste só para o app todo, que vale nas duas faixas do crossfade e continua
salvo ao fechar o app.

- **Equalizador** (chave): ligado, o som muda em até 1 s, sem corte nem estalo. Desligado, o som é igual ao de
  sempre, e dá para preparar o ajuste antes (o som só muda ao ligar). Com ele ligado, o painel do player mostra o
  ícone do equalizador
- **Presets**: *Normal*, os seus e os prontos (*Mais grave*, *Mais agudo*, *Grave e agudo*, *Rock*, *Pop*,
  *Acústico*, *Eletrônico*). Trocar de preset com um ajuste não salvo mostra *Desfazer*
- **10 faixas** (31 Hz a 16 kHz), de −12 a +12 dB: arraste o slider (ele anda a partir do valor atual) ou toque nele
  e use − e +. Mexer numa faixa não altera o preset: aparece *Alterado*
- **Salvar como**, **Atualizar** (grava no preset seu em uso) e, no menu ⋮, **Renomear** e **Excluir**
- **Evitar distorção** (chave, começa desligada): ligada, quando uma faixa é reforçada o volume geral desce o
  bastante para não distorcer, e a aba mostra quanto (ex.: *−6,5 dB*); compense no volume ou na mesa. Desligada,
  o volume não muda, e reforços fortes podem distorcer. Vale também para *Incluir o equalizador* na exportação
- O click e a contagem não passam pelo equalizador. Para gravar o som equalizado num arquivo, use *Incluir o
  equalizador* em *Exportar faixa* (aba *Avançado*)

## Cortar música

Toque em ✂ no topo, busque a música e toque nela.

- **Escolher o trecho**: arraste as duas bolinhas da barra, ou ajuste *Início* e *Fim* em passos de 0,1 s e 1 s
- **Prévia**: *Ouvir* toca a partir do início do trecho, ou os últimos 5 s antes do fim, e para sozinha no fim.
  Com a prévia no ponto certo, *Usar … da prévia* marca ali o início ou o fim.
  Enquanto uma música estiver tocando no app, a prévia fica desligada, para não sair no som do culto
- **Fade no início e no fim**: sem, 1 s, 3 s ou 5 s. Mesmo com *Sem*, as pontas ganham um fade
  curtíssimo, que evita o estalo do corte
- *Cortar e salvar* grava o trecho como uma música nova (M4A) em `Music/PlayerAll`, que aparece em *Músicas*;
  o arquivo original continua igual. No fim, dá para adicioná-la direto a uma lista
- Funciona com MP3 e M4A; leva alguns segundos e pode ser feito com música tocando

## Baixar do YouTube

Use só com conteúdo próprio, livre ou autorizado.

- **Link de vídeo**: baixa só o áudio, que aparece na aba *Músicas*
- **Link de playlist**: baixa todos os áudios e cria uma lista com o mesmo nome e a mesma ordem.
  Baixar a mesma playlist de novo completa essa lista, sem criar outra
- **Vídeo aberto dentro de uma playlist**: o app pergunta se baixa só o vídeo ou a playlist inteira
- O que já está no celular não é baixado de novo
- Continua em segundo plano, com progresso e *Cancelar* na notificação
- Se algum vídeo falhar (privado, removido…), os outros continuam; no fim, *Ver falhas* mostra quais
  faltaram e permite tentar de novo
- Os arquivos (M4A, sem perda de qualidade) ficam na pasta `Music/PlayerAll` e não são apagados com o app
- O primeiro download demora um pouco mais, porque prepara os componentes e busca a versão atual do yt-dlp
- Precisa de um celular de 64 bits; nos outros, o resto do app funciona normalmente
- Não baixa transmissões ao vivo em andamento, "Mix" do YouTube nem listas privadas

## Como gerar o APK

A cada `git push` no GitHub, o GitHub Actions compila o app sozinho
(aba **Actions**). Quando terminar, o APK aparece em **Releases** →
`PlayerAll.apk`. Abra esse link no celular, baixe e instale
(o Android pede para permitir "instalar apps desconhecidos" na primeira vez).

Versões novas instalam por cima da anterior sem perder as listas: não é preciso desinstalar.

## Atualizar pelo app

Ao abrir, o app procura uma versão nova e mostra um aviso no topo; toque em *Atualizar*. Ele baixa, instala e
fecha; depois é só abrir de novo. O Android pode pedir para permitir a instalação na primeira vez e, em alguns
celulares, para confirmar cada atualização. O aviso não aparece com música tocando, e nada é instalado sem o seu
toque. Para procurar na hora: *Configurações → Verificar*.

## Estrutura

```
app/src/main/java/com/nico/padplayer/
├── PlayerApp.kt              inicialização
├── data/                  MP3 do celular, listas (JSON) e preferências
├── download/              áudio do YouTube: fila, yt-dlp, gravação e notificação
├── trim/                  cortar música e exportar a faixa alterada: fades, efeitos e recodificação em M4A
├── update/                atualização do app pelas Releases do GitHub
├── analysis/              detecção de BPM, batidas e tom
├── player/PlayerEngine.kt    motor com 2 players: fade, crossfade, loop
├── player/ClickProcessor.kt  click somado ao som de cada player; CountIn.kt: contagem
├── player/EqProcessor.kt     equalizador de cada player (antes do click); Equalizer.kt: ajuste e presets
├── player/PlayerService.kt   serviço em primeiro plano + notificação
└── ui/                    telas (Jetpack Compose)
```

Feito em Kotlin, Jetpack Compose, Media3 (ExoPlayer) e yt-dlp (youtubedl-android). Android 8.0 ou superior.
