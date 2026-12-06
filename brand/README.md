# OffArk: exploración de marca v0.1

Vista previa: abrir [`preview.html`](preview.html). Capturas: `preview.png` (escritorio) y `preview-mobile.png` (390 px).

| Archivo | Qué es |
|---|---|
| `logo-{a,b,c}-symbol.svg` | Símbolo: 48×48, formas macizas; sirve como icono adaptativo y como favicon |
| `logo-{a,b,c}-lockup.svg` | Símbolo + wordmark "OffArk" (texto editable: pasarlo a trazos antes de publicar) |
| `palette.md`, `tokens.json` | Paleta en modo claro, oscuro y noche (rojo), con ratios WCAG |
| `icons/*.svg` | 6 iconos de categoría de muestra (24×24, trazo 2, `currentColor`) |
| `preview.html` | Todo junto, autocontenido (solo carga Google Fonts) |

## Conceptos

**A · Arca-farol (Lantern Ark)**: un casco de arca que también es una lámpara de aceite con su llama.
Cuenta la promesa entera: "el conocimiento sigue encendido cuando todo se apaga". Es cálido y familiar, nada bélico. Son solo dos formas macizas, así que se lee igual a 16 px que a 48 px.
Riesgo: alguien puede leerlo como "barco en llamas". Se evita con una llama pequeña y separada del casco.

**B · Arca apagada (Power-Off Ark)**: el símbolo universal de encendido/apagado con un casco ámbar dentro.
Dice "Off" al instante y en cualquier idioma. Es técnico y limpio.
Riesgo: se parece a cualquier botón de encendido (cuesta diferenciarlo y registrarlo como marca), y el anillo pierde detalle a 16 px.

**C · Pendrive-brújula (Compass Drive)**: un pendrive con cuerpo de escudo-quilla y una aguja de brújula.
Representa el producto físico (el USB) y la idea de orientarse.
Riesgo: tiene más piezas (conector, agujeros, aguja) y es el más débil a 16 px. Además, el escudo empuja hacia lo "seguridad / militar".

## Recomendación: A (Arca-farol)

- Es el más simple (dos formas) y el que mejor se lee como icono, como favicon, en modo noche y en monocromo.
- Es el único que transmite **calma y cuidado** (hogar, lámpara) en lugar de tecnología o defensa, que es lo que encaja con familias.
- El ámbar de la llama le da a la marca un color propio que no compite con el rojo de emergencia.
- B queda como alternativa si se quiere subrayar el "Off". Su wordmark (Manrope, "Off" fino + "Ark" grueso) se puede combinar con el símbolo A.

## Iconos de categoría

Estilo: contorno, rejilla de 24, trazo de 2 px, extremos redondeados y `currentColor`. Es el mismo lenguaje que **Lucide** (licencia ISC); la alternativa es **Tabler Icons** (MIT).
Propuesta: usar Lucide para todo y dibujar a mano solo lo que falte (nudos). Antes de cerrar la lista, comprobar los nombres en lucide.dev.

| Categoría | Icono | Fuente |
|---|---|---|
| emergencia | sirena | propio (`icons/emergencia.svg`; alt. Lucide `siren`) |
| evacuacion | `footprints` (alt. `route`) | Lucide |
| naturaleza | `trees` | Lucide |
| primeros_auxilios | cruz en cuadrado redondeado | propio (alt. Lucide `square-plus`) |
| salud | `pill` | Lucide |
| vulnerables | `baby` | Lucide |
| salud_mental | `brain` (alt. `heart-handshake`) | Lucide |
| agua | gota | propio (alt. Lucide `droplet`) |
| comida | `soup` | Lucide |
| fuego_energia | llama + rayo | propio (alt. Lucide `flame`) |
| refugio | `tent` (alt. `house`) | Lucide |
| higiene | `shower-head` (alt. `bath`) | Lucide |
| orientacion | `compass` | Lucide |
| nudos | nudo | **propio** (Lucide no tiene ninguno) |
| senales | ondas de radio | propio (alt. Lucide `radio`) |
| reparaciones | `wrench` | Lucide |
| huerto_animales | `sprout` | Lucide |
| mascotas | `paw-print` | Lucide |
| seguridad | `shield` | Lucide |
| comunidad | `handshake` (alt. `users`) | Lucide |
| despues | `file-text` | Lucide |
| preparacion | `backpack` | Lucide |
| mi_plan | `clipboard-list` | Lucide |
| usar_offark | `smartphone` | Lucide |

En Android, los SVG se convierten a VectorDrawable (Android Studio > Vector Asset). La atribución de Lucide (ISC) va en la pantalla de licencias.

## Siguientes pasos

1. Elegir un concepto (o mezclar, p. ej. símbolo A + wordmark B) y probarlo con 3 a 5 familias: qué les sugiere y si se lee al sol y de noche.
2. Buscar anterioridades del símbolo junto con la marca (EUIPO/OEPM, clases 9 y 42).
3. Afinar el símbolo sobre la retícula del icono adaptativo de Android (108 dp, zona segura de 66 dp), sacar el icono monocromo (Android 13+) y dibujar a mano el favicon de 16 px.
4. Pasar el wordmark a trazos y ajustar el espaciado entre letras; sacar las versiones monocroma y noche.
5. Llevar `tokens.json` a `colors.xml` y al tema de Compose (claro, oscuro, noche) y añadir el selector de modo noche en la app.
6. Completar las 23 categorías con Lucide + el nudo propio, y comprobar que todas se distinguen a 24 px.
