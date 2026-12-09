# PlayerAll

App Android para tocar **músicas e pads no louvor**. O app não vem com músicas: ele encontra os
arquivos **MP3 que já estão no celular**, baixa áudio do YouTube e permite montar listas para o culto.

## Funções

- Encontra todos os MP3 do celular automaticamente (busca por nome ou pasta)
- **Listas de reprodução**: criar, renomear, excluir, reordenar e remover músicas
  - **Mudar a ordem**: segure o ícone ☰ da música, arraste e solte na posição desejada
  - **Remover**: toque no ✕ e confirme; o arquivo continua no celular
  - **Remover várias**: segure uma música (ou toque no ícone de seleção no topo), marque as outras e toque em *Remover*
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
- **Parar**: toque = para com fade · segurar = corta na hora
- Duração do fade ajustável (0,5 s a 15 s)
- **Recolher o player**: toque no nome da música (ou na alça acima dele) ou arraste para baixo, e o painel fica
  só com o nome, pequeno, e os botões anterior, tocar/pausar e próximo. Toque ou arraste para cima para abrir de novo
- **Ordem aleatória** (botão 🔀): vale para próximo/anterior e para *Seguir lista*; toca todas antes de repetir.
  Começa sempre desligada quando o app é iniciado
- Continua tocando com a tela apagada, com um **player na notificação**: capa, barra de tempo para avançar,
  ordem aleatória, anterior, tocar/pausar, próximo e o modo *Ao terminar a música*.
  Para *Parar*, use o botão dentro do app
- **Capa na notificação**: a que vem no arquivo ou, nos áudios baixados, a miniatura do vídeo
- Atende aos botões do fone e de controles Bluetooth (tocar, pausar, próximo, anterior)
- Pausa sozinho se o cabo P2/fone for desconectado (evita o som sair no alto-falante)
- Opção "Manter tela ligada"
- **Baixar áudio do YouTube** (botão ⬇ no topo, ou *Compartilhar → PlayerAll* no YouTube)
- **Cortar música** (botão ✂ no topo): salva um trecho como música nova, sem mexer no original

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
├── trim/                  cortar música: escolha do trecho, fades e recodificação em M4A
├── update/                atualização do app pelas Releases do GitHub
├── player/PlayerEngine.kt    motor com 2 players: fade, crossfade, loop
├── player/PlayerService.kt   serviço em primeiro plano + notificação
└── ui/                    telas (Jetpack Compose)
```

Feito em Kotlin, Jetpack Compose, Media3 (ExoPlayer) e yt-dlp (youtubedl-android). Android 8.0 ou superior.
