# OffArk: paleta v0.1

Una sola paleta en tres modos. Fuente de verdad: [`tokens.json`](tokens.json).
Ratios calculados con la fórmula de luminancia relativa de WCAG 2.x. AA para texto normal pide 4.5:1 o más; AAA pide 7:1 o más.

**Idea**: teal profundo (confianza, agua, calma) + ámbar farol (la luz que se mantiene encendida).
El rojo se reserva **solo** para emergencia. Nada de verde militar, negro táctico ni camuflaje.

## Colores

| Token | Claro | Oscuro | Noche (rojo) | Uso |
|---|---|---|---|---|
| bg | `#F7F5F0` | `#0E1518` | `#000000` | Fondo de pantalla (papel cálido en claro: deslumbra menos al sol) |
| surface | `#FFFFFF` | `#172126` | `#140404` | Tarjetas y tiles |
| surface2 | `#ECE8DF` | `#1F2C32` | `#220808` | Chips y zonas secundarias |
| border | `#D5CFC2` | `#2E3E45` | `#3A0E0A` | Bordes (decorativo, sin texto) |
| text | `#14212B` | `#EDF2F2` | `#FF6B5E` | Texto principal |
| textMuted | `#4A5A63` | `#A7B6BA` | `#D9544A` | Texto secundario |
| primary | `#0E5A66` | `#5CC2CC` | `#FF6B5E` | Marca, iconos, enlaces |
| onPrimary | `#FFFFFF` | `#0E1518` | `#000000` | Texto sobre primary |
| accent | `#E8A33D` | `#F2B84B` | `#FF8A70` | Llama/farol y resaltados (en claro, como relleno y no como texto) |
| accentText | `#8A5A00` | `#F2B84B` | `#FF8A70` | Cuando el acento va como texto |
| emergency | `#C62828` | `#C9302C` | `#6E0A06` | Botón "Emergencia ahora" y alertas críticas |
| onEmergency | `#FFFFFF` | `#FFFFFF` | `#FFB4AB` | Texto sobre emergency |
| success | `#2E7D32` | `#5BC27A` | `#FF6B5E` | OK, USB detectado |
| warning | `#F2B705` | `#F2C14E` | `#FF8A70` | Aviso (relleno con texto oscuro encima) |

**Modo noche**: todo en rojo sobre negro puro para conservar la visión nocturna (y de paso ahorrar batería en pantallas OLED).
En este modo success y warning dejan de distinguirse por el color, así que **siempre van con icono y texto**: el significado nunca depende solo del color.

## Contraste (texto / fondo)

| Par | Claro | Oscuro | Noche |
|---|---|---|---|
| text / bg | 15.03 AAA | 16.31 AAA | 7.52 AAA |
| text / surface | 16.38 AAA | 14.50 AAA | 7.17 AAA |
| text / surface2 | 13.40 AAA | 12.69 AAA | 6.79 AA |
| textMuted / bg | 6.57 AA | 8.82 AAA | 5.32 AA |
| textMuted / surface | 7.16 AAA | 7.83 AAA | 5.07 AA |
| primary / bg | 7.21 AAA | 8.82 AAA | 7.52 AAA |
| primary / surface | 7.86 AAA | 7.83 AAA | 7.17 AAA |
| onPrimary / primary | 7.86 AAA | 8.82 AAA | 7.52 AAA |
| onAccent / accent | 7.59 AAA | 10.30 AAA | 9.12 AAA |
| accentText / bg | 5.44 AA | 10.30 AAA | 9.12 AAA |
| onEmergency / emergency | 5.62 AA | 5.33 AA | 7.24 AAA |
| success / surface | 5.13 AA | 7.37 AAA | 7.17 AAA |
| onWarning / warning | 9.01 AAA | 10.99 AAA | 9.12 AAA |

**Los 39 pares pasan AA.** Notas:
- El ámbar `#E8A33D` usado como *texto* sobre el fondo claro no llega a AA. Para texto se usa `accentText` (`#8A5A00`).
- A pleno sol: modo claro con texto `#14212B` (15:1) y botones grandes. El botón de emergencia lleva texto de 22 px en negrita.

## Tipografía

- **Atkinson Hyperlegible** (Braille Institute, SIL OFL 1.1): para toda la interfaz y el texto. Está diseñada para personas con baja visión y distingue bien `Il1` y `0O`, justo lo que hace falta bajo estrés.
- **Manrope** (SIL OFL 1.1): solo para el wordmark, si se elige el concepto B.
- Las dos se pueden empaquetar en el APK (copiando `OFL.txt` junto a las fuentes).
