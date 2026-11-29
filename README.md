# HaxMacro

Bot para o Hax Boost (Android): acha a bola e o seu jogador pela cor na tela, vai para trás da bola
e empurra/chuta em direção ao gol. Toca no joystick e no CHUTAR via Acessibilidade.

## Como gerar o APK
Suba esta pasta num repositório do GitHub (branch main). O Actions gera o APK em "Actions > Build APK > Artifacts".

## Como usar
1. Instale o APK. Se a Acessibilidade ficar cinza: Configurações > Apps > HaxMacro > ⋮ > "Permitir configurações restritas".
2. Abra o HaxMacro, escolha time / lado de ataque / cor da bola.
3. Passos 1, 2 e 3 (no 3, escolha "Tela inteira").
4. Abra o Hax Boost em paisagem, com o chat aberto, e toque em "BOT: OFF" para ligar.

## Ajustes
`Config.kt`: área do campo (ROI_*) e posição do joystick/CHUTAR, em fração da tela.
Limitações: se houver outro jogador da mesma cor, ele pode ser confundido com você.
