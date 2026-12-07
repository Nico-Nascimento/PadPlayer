# Pad Player

App Android para tocar **pads no louvor**. O app não vem com pads: ele encontra os
arquivos **MP3 que já estão no celular** e permite montar listas para o culto.

## Funções

- Encontra todos os MP3 do celular automaticamente (busca por nome ou pasta)
- **Listas de reprodução**: criar, renomear, excluir, reordenar (▲▼) e remover pads
- **Pausar com fade-out** e **voltar a tocar com fade-in**
- **Próximo/anterior com crossfade**: o pad novo entra enquanto o atual sai, sem buraco no som
- **Ao terminar o pad** (botão ao lado do ▶):
  - *Repetir pad*: loop infinito do mesmo pad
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
`PadPlayer.apk`. Abra esse link no celular, baixe e instale
(o Android pede para permitir "instalar apps desconhecidos" na primeira vez).

Versões novas instalam por cima da anterior sem perder as listas.

## Estrutura

```
app/src/main/java/com/nico/padplayer/
├── PadApp.kt              inicialização
├── data/                  MP3 do celular, listas (JSON) e preferências
├── player/PadEngine.kt    motor com 2 players: fade, crossfade, loop
├── player/PadService.kt   serviço em primeiro plano + notificação
└── ui/                    telas (Jetpack Compose)
```

Feito em Kotlin, Jetpack Compose e Media3 (ExoPlayer). Android 8.0 ou superior.
