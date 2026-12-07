# PlayerAll

App Android para tocar **músicas e pads no louvor**. O app não vem com músicas: ele encontra os
arquivos **MP3 que já estão no celular** e permite montar listas para o culto.

## Funções

- Encontra todos os MP3 do celular automaticamente (busca por nome ou pasta)
- **Listas de reprodução**: criar, renomear, excluir, reordenar (▲▼) e remover músicas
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
- Continua tocando com a tela apagada, com controles na notificação
- Pausa sozinho se o cabo P2/fone for desconectado (evita o som sair no alto-falante)
- Opção "Manter tela ligada"

## Como gerar o APK

A cada `git push` no GitHub, o GitHub Actions compila o app sozinho
(aba **Actions**). Quando terminar, o APK aparece em **Releases** →
`PlayerAll.apk`. Abra esse link no celular, baixe e instale
(o Android pede para permitir "instalar apps desconhecidos" na primeira vez).

Versões novas instalam por cima da anterior sem perder as listas.

## Estrutura

```
app/src/main/java/com/nico/padplayer/
├── PlayerApp.kt              inicialização
├── data/                  MP3 do celular, listas (JSON) e preferências
├── player/PlayerEngine.kt    motor com 2 players: fade, crossfade, loop
├── player/PlayerService.kt   serviço em primeiro plano + notificação
└── ui/                    telas (Jetpack Compose)
```

Feito em Kotlin, Jetpack Compose e Media3 (ExoPlayer). Android 8.0 ou superior.
