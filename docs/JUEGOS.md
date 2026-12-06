# Juegos (herramienta «Juegos», grupo Ocio)

Juegos propios, sin descargas y sin internet, en los 4 idiomas (es, en, fr, pt). Pedido del propietario
el 21 nov 2026: «muchos juegos, con un móvil o con varios, multi idioma».

## Cómo se juega

| Modo | Qué hace |
|---|---|
| Solo | Juegos de un jugador (sudoku, solitario…) |
| Contra la máquina | El móvil juega los demás asientos (`Rules.ai`) |
| En este móvil | Varios jugadores se pasan el móvil. Si el juego tiene información oculta (`hidden = true`: cartas, flota), la pantalla se tapa entre turnos |
| Entre varios móviles | Misma wifi o punto de acceso de uno de ellos, sin internet. Un móvil crea la partida y los demás la ven en «Partidas cerca» |

## Arquitectura (`app/composeApp/src/commonMain/kotlin/org/offark/app/games/`)

- `GameKit.kt` — `Rules<S, M>`: reglas puras y deterministas con el `Random` que se les da.
  - `start`, `turn` (asientos que pueden mover: varios a la vez en el quiz), `apply` (null = no permitido),
    `winners` (null = sigue; lista vacía = empate o partida en solitario perdida), `view` (lo que ve cada
    asiento: cartas ajenas ocultas), `ai` (jugador máquina), `anyMove` (cualquier jugada válida; para los
    juegos en solitario, que no tienen máquina), `score`.
  - Estado `S` y jugada `M` son `@Serializable`: viajan en JSON entre móviles.
- `Sessions.kt` — `GameDef` (id estable, emoji, textos, reglas, nº de jugadores, `hidden`, tablero
  `@Composable`), `HostSession` (el móvil que tiene la partida: aplica jugadas, mueve la máquina).
- `net/` — `GameLink` (datagramas IPv6 link-local, solo Android, mismas reglas que Reticulum por wifi:
  `KitNetworkIsolationTest.gamesStayLocal`) y `GameNet` (salas, unirse, vistas y jugadas con reenvío:
  no hace falta canal fiable). El anfitrión es la autoridad; los invitados solo dibujan su vista y
  mandan jugadas.
- `ui/GamesTool.kt` — portada, elegir modo, salas, pantalla de juego (cabecera con turnos y puntos,
  tapar pantalla entre turnos, resultado, «Otra partida»).
- `Games.kt` — la lista de juegos.

## Añadir un juego

1. `games/<nombre>/<Nombre>.kt` con `object X { State, Move, rules, def, Board }` — modelo:
   `tictactoe/TicTacToe.kt`.
2. Textos en `composeResources/values{,-es,-fr,-pt}/game_<nombre>.xml`: título, subtítulo, ayuda
   («Cómo se juega») y lo que muestre el tablero. **Nunca texto fijo en el código.**
3. Una línea en `Games.kt` (y su sección de la portada en `sectionOf`: quiz, cartas, tablero, dados y
   fichas, lápiz y papel; los de un jugador van solos a «Para uno»).
   Mensajes con el nombre de un jugador: el propio jugador tiene su texto («Has puesto…», «You played…»),
   nunca «Tú pone…».
4. Pruebas en `androidUnitTest/.../games/`. `GamesTest.everyGamePlaysToTheEnd` juega ya partidas
   enteras de cada juego con `anyMove` y comprueba el JSON de jugadas y vistas.

Reglas del tablero:
- Va dentro de una columna con scroll: nada de `fillMaxSize` ni `weight` en vertical. Usar
  `aspectRatio`, alturas fijas o `widthIn(max = …)`.
- Pulsar solo si `board.myTurn`. Zonas táctiles de al menos 40–48 dp.
- Colores del tema (`MaterialTheme.colorScheme`); claro y oscuro.
- Para abrir una guía o herramienta desde el tablero: `LocalGameLink.current?.invoke("guide:<id>")`
  (`GameLinks.kt`; null donde no se puede abrir nada: ocultar el enlace). Lo usa el quiz.

Barajas:
- `cards/` — baraja española (40 cartas, dibujada con formas en `SpanishFaces.kt`): del 1 al 7 con su número
  de palos en la colocación tradicional (espadas y bastos cruzados en el 2 y el 3), sota, caballo y rey como
  figuras (paje de pie, jinete a caballo, rey con corona) con su palo, y el marco con las «pausas» de cada palo
  (oros ninguna, copas una, espadas dos, bastos tres). Por debajo de 50 dp de ancho se simplifica (número y un
  palo grande). Juegos: brisca, escoba, cinquillo (cada palo se ve en la mesa como una escalera, del 1 al rey en
  su sitio), siete y media.
- `french/` — baraja francesa internacional (52 cartas ♠♥♦♣, A–K, sin comodines; `FCard`, `FrenchDeck`,
  `Tricks` para juegos de bazas). Cara dibujada en código (`FrenchCardFace`: valor y palo arriba a la
  izquierda para que se lea aunque la carta esté medio tapada, palos rojos y negros, cara clara en los dos
  temas, reverso del tema; el centro en `FrenchFaces.kt`: del 2 al 10 los palos en la colocación estándar y
  J, Q, K con un busto dibujado cuando la carta mide ≥ 44 dp y no está tapada; si no, un palo grande) y la
  mano en `FrenchHand` (se parte en varias filas). El solitario usa la misma cara. Valores en la esquina por
  idioma (`fcards_ranks`: J Q K; V D R en francés). Juegos: corazones, picas (por parejas), ocho loco,
  pesca, veintiuno (1–5 contra la banca del móvil, solo fichas) y carta blanca (solitario de casillas
  libres; `anyMove` se rinde tras 60 jugadas sin subir carta, para que las pruebas acaben).

Quiz (`quiz/`): las preguntas salen de las guías y solo preguntan lo que estas dicen. `QuizBank.kt` (id,
categoría, guía) y los textos en `composeResources/files/games/quiz/<idioma>.json` (pregunta, 4 opciones
con la buena primero, porqué). `QuizTest` comprueba los 4 idiomas y que cada guía existe.

Idiomas:
- Lo que las reglas necesitan (palabras del ahorcado, respuestas del quiz) va en Kotlin, porque las
  reglas son síncronas.
- En red, cada móvil muestra los textos en su idioma cuando el estado lleva identificadores (quiz). Si
  el contenido depende del idioma (palabras), manda el idioma del anfitrión y va en el estado.

Solo juegos originales o tradicionales de dominio público (ajedrez, damas, baraja española, dominó,
oca, parchís…). Nunca copias de juegos comerciales concretos (nombre, arte o reglas propias de marca).
