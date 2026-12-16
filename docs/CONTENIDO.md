# Contenido: taxonomía, formato y prioridades

## Principio

**Lo máximo posible dentro de la app, ocupando lo mínimo.** Texto + esquemas
SVG (vectoriales: pocos KB, nítidos a cualquier tamaño, traducibles). Fotos solo
si son imprescindibles, en WebP. Presupuesto objetivo: **< 20 MB** para todas las
guías de un idioma.

La información extendida (artículos largos, libros, mapas) va en **Mi kit**
(pendrive, microSD o memoria del móvil) y cada guía enlaza a ella con `usb:`.
En el texto se cita al final con "➕ Más información en Packs: …" (EN: "➕ More in Packs: …").
Solo se pueden citar bibliotecas que ofrece algún pack de `catalog/manifest.yaml` (`profiles` no vacío,
sin `third_party`), en el idioma de la guía, en inglés o `mul`: `tools/build-content.mjs` falla si no
(23 nov 2026). Nada de "instala Kiwix/OsmAnd/…": todo se lee dentro de OffArk.

**Ayuda de la app ("Usar OffArk", 17 nov 2026):** guías cortas sobre cómo usar OffArk, repartidas
por la categoría que les toca (Mi kit y Tu preparación en `preparacion`, mapas en `orientacion`,
mensajes en `senales`, batería en `fuego_energia`). Llevan "OffArk" en el título y las etiquetas
`OffArk` + `ayuda`/`help` + `usar la app`/`using the app`. Lo que aún no está en la app (p. ej. la mesh)
se marca "cuando esté activada en tu versión".

## Escenario base: puede que no haya ayuda (17 nov 2026)

OffArk está pensado también para una catástrofe amplia, **con teléfonos y
servicios de emergencia caídos**. Por eso:

| Regla | Detalle |
|---|---|
| Las guías enseñan a **resolverlo uno mismo** | Nunca dependen de que alguien conteste al teléfono |
| **Nada de "llama al 112" como primera línea** ni repetido | Un único aviso general en la app (primer arranque y Ajustes) |
| Mención discreta solo donde marca la diferencia | RCP, hemorragia grave, parto, ahogamiento, intoxicación…: una línea secundaria "Si hay servicios de emergencia disponibles, avísales", **sin número concreto** |
| Números de emergencia **por país** | Nunca "112 Europa / 911 América" en las guías: la app muestra el número del país elegido (tabla `data/emergency-numbers.json`) |
| Pensar en **"si no llega ayuda"** | En salud y primeros auxilios: qué vigilar y cómo cuidar durante horas o días |

## Taxonomía (v2, 17 nov 2026)

| # | Slug | Categoría | Guías rápidas (✅ hecho) | Prioridad |
|---|---|---|---|---|
| 🆘 | `emergencia` | **Emergencia ahora** | ✅ terremoto, incendio en casa, inundación, apagón, nube tóxica, ola de calor · tormenta/huracán, nevada y frío extremo, incendio forestal, tsunami, corte de agua, epidemia, accidente nuclear/radiológico | P0 |
| 🚶 | `evacuacion` | **Evacuar y desplazarse** | ¿Me voy o me quedo?, evacuar a pie, en coche, refugios oficiales, atrapado en el coche | P0 |
| 🌲 | `naturaleza` | **Perdido en la naturaleza** | Regla STOP, pasar la noche, hacerse encontrar, prever el tiempo sin tecnología | P1 |
| 🩹 | `primeros_auxilios` | **Primeros auxilios** | ✅ RCP, atragantamiento, hemorragias, PLS, quemaduras, hipotermia, golpe de calor, fracturas · heridas, picaduras y mordeduras, ojos, convulsiones, shock, ahogamiento | P0 · contraste ≥ 2 fuentes + aviso |
| 💊 | `salud` | **Salud sin médico** | Diarrea y deshidratación (SRO OMS), fiebre, infecciones de heridas, medicación crónica, dolor dental, parto de emergencia · ✅ cuidar a un enfermo en casa | P1 · contraste ≥ 2 fuentes + aviso |
| 👶 | `vulnerables` | **Personas vulnerables** | Bebés, mayores, discapacidad, embarazo | P1 |
| 🧠 | `salud_mental` | **Salud mental y niños** | Ansiedad y calma, duelo, explicar la situación a niños, juegos sin luz | P1 |
| 💧 | `agua` | **Agua** | ✅ potabilizar, cuánta guardar · encontrar agua, almacenarla, filtro casero · ✅ desinfección solar (SODIS), lejía para bidones y depósitos, pozos y manantiales | P0 |
| 🍲 | `comida` | **Comida** | Despensa, conservar sin nevera, raciones, cocinar con poco combustible · ✅ bichos en la despensa | P1 |
| 🔥 | `fuego_energia` | **Fuego, calor y energía** | Encender fuego, cocinar sin luz, monóxido de carbono, cargar el móvil sin red, ahorrar batería, baterías y solar · ✅ generador sin riesgos, electricidad de 12 V (cables y fusibles) | P1 |
| 🏠 | `refugio` | **Refugio** | Aislar casa en apagón, refugio improvisado, ropa por capas | P1 |
| 🧼 | `higiene` | **Higiene y saneamiento** | Lavado de manos sin agua corriente, letrina, residuos, químicos que no se mezclan · ✅ letrina de zanja y de pozo (largo plazo), lavar ropa a mano y aguas grises, dientes sin pasta, regla sin tiendas, mosquitos, moscas y ratas | P1 |
| 🧭 | `orientacion` | **Orientación** | Brújula, sol y estrellas, leer mapas, coordenadas | P1 |
| 🪢 | `nudos` | **Nudos y cuerdas** | ✅ 10 nudos + elegir nudo | P1 |
| 📡 | `senales` | **Comunicación y señales** | ✅ SOS y señales, radio básica | P0 |
| 🔧 | `reparaciones` | **Herramientas y reparaciones** | Kit básico, reparaciones de emergencia | P2 |
| 🌱 | `huerto_animales` | **Agricultura y ganadería** | ✅ 21 guías: huerto, suelo, patatas, cereales, plagas, riego, semillas, gallinas y pollitos, conejos, cabras, ovejas, cerdos, abejas, forraje, animales enfermos | P2 |
| 🐾 | `mascotas` | **Mascotas** | Botiquín y evacuación con mascotas | P2 |
| 🛡️ | `seguridad` | **Seguridad** | Rebajar tensiones, estafas tras desastres, seguridad en casa (sin armas) | P2 |
| 🤝 | `comunidad` | **Comunidad** | Organizar a los vecinos, turnos, trueque y efectivo | P2 |
| 📄 | `despues` | **Después del desastre** | Volver a casa con seguridad, limpieza tras inundación, seguros y ayudas | P1 |
| 🎒 | `preparacion` | **Preparación** | ✅ mochila, kit 72 h, botiquín, documentos · kit de coche, kit de trabajo, revisión anual | P0 |
| 📋 | `mi_plan` | **Mi plan** | Plan familiar (editable), contactos, salud de la familia, puntos de encuentro | P0 |
| 📱 | `usar_offark` | **Usar OffArk** | Ayuda de la app: tu preparación en 5 pasos, preparar Mi kit, mapas sin conexión, mensajes sin red y red mesh, ahorrar batería, proteger mis datos (PIN), compartir OffArk sin internet | P1 |

**Guías propias en lugar de bibliotecas de terceros (23 nov 2026):** al quitar del catálogo los ZIM con
licencia dudosa (`catalog/manifest.yaml`: post-disaster, water, food-preparation, Low-tech Magazine) se
escribieron 12 guías originales para lo que más faltaba en semanas o meses sin ayuda (las marcadas ✅ en
agua, higiene, comida, fuego_energia y salud). Texto propio, cifras contrastadas con CDC, EPA, OMS, Esfera,
NHS, FDA y extensiones universitarias; fuentes en la cabecera de cada guía.

**Fuera de las guías rápidas:** identificación de plantas y setas comestibles.
Un error es mortal y no cabe en una tarjeta; va solo al contenido extendido y
con advertencias.

## Tipos de pieza (`type:` en la cabecera)

| Tipo | Uso |
|---|---|
| `guide` | Pasos numerados, una acción por paso, con esquema |
| `checklist` | Lista `- [ ]` marcable; guarda el progreso en el móvil |
| `calculator` | Bloque ```calculator (inputs, constants, formula, output) |
| `decision` | Árbol sí/no en un bloque ```decision (ver abajo) |
| `template` | **Formulario editable** en un bloque ```form; lo rellenado se guarda **cifrado** en el móvil |
| Tips | `content/<idioma>/tips.yaml`: microconsejos de 1–2 frases con `id`, `category` |
| Esquema | SVG reutilizable entre idiomas (el texto va en `.i18n.yaml`) |

### Bloque `decision`

```decision
start: q1
nodes:
  q1: { ask: "¿Te han ordenado evacuar?", yes: go, no: q2 }
  q2: { ask: "¿Tu casa es segura?", yes: stay, no: go }
  go:   { result: "Vete ya", guide: evacuar-a-pie }
  stay: { result: "Quédate", guide: kit-72h-casa }
```

### Bloque `form` (plantillas editables)

```form
sections:
  - title: "Punto de encuentro"
    fields:
      - { key: meet_near, label: "Cerca de casa", type: text, hint: "Portal, farola…" }
      - { key: meet_far,  label: "Fuera del barrio", type: text }
  - title: "Personas"
    repeat: true           # el usuario añade tantas como quiera
    fields:
      - { key: name,  label: "Nombre", type: text }
      - { key: phone, label: "Teléfono", type: phone }
      - { key: notes, label: "Salud / medicación", type: textarea }
```

Tipos de campo: `text`, `textarea`, `phone`, `date`, `number`, `location`, `checkbox`.
Las claves (`key`) son iguales en todos los idiomas; solo cambian `label` y `hint`.
**Lo rellenado nunca va al repo ni sale del móvil** salvo que el usuario lo exporte.

## Formato de una guía

Markdown con cabecera YAML. Ejemplo: [`content/es/agua/potabilizar.md`](../content/es/agua/potabilizar.md).

| Campo | Para qué |
|---|---|
| `id` | Igual en todos los idiomas: enlaza traducciones |
| `category` | Una de la taxonomía |
| `priority` | P0–P2: orden en el menú y en el modo emergencia |
| `read_time` | Minutos de lectura |
| `review` | `pending` → `sourced` (1 fuente oficial) → `cross-checked` (≥ 2 fuentes que coinciden). No hay revisor sanitario: ver [backlog](BACKLOG.md) |
| `sources` | Fuentes oficiales en las que se basa |
| `usb` | Enlaces al contenido extendido del pendrive |
| `review_due` | Opcional. `AAAA-MM`: cuándo volver a comprobar si las recomendaciones han cambiado (ver abajo) |
| `guidelines` | Opcional. Versión de las guías clínicas en que se basa, corta: `"ERC 2025 · AHA 2025"` |

### Pictograma de un paso (Lectura fácil, F39)

En *Lectura fácil* cada párrafo o punto de lista sale como una tarjeta con un pictograma OpenMoji.
Por defecto se elige solo, por palabras clave (`guide_steps` en
[`data/pictogramas.json`](../data/pictogramas.json)); si no hay uno claro, no se pone ninguno. Los pasos
que empiezan por "No/Nunca/Don't…" y los que están bajo un título `⚠️ No` / `⚠️ Nunca` nunca llevan
pictograma automático, y dentro de un paso todo lo que va de una negación ("no", "sin", "nada", "never",
"nothing"…) al final de su frase (hasta la siguiente coma, punto, dos puntos, paréntesis o guion) no
cuenta: "Tápale y no le des nada de beber" no saca el grifo. Para fijarlo a mano, un comentario HTML en el
propio paso:

```markdown
1. **Anota la hora** (en la piel o en el torniquete). <!-- picto: time -->
2. Persona boca arriba, sobre suelo firme. <!-- picto: none -->
```

- `id` = un pictograma de `data/pictogramas.json`; `none` = ninguno. `build-content.mjs` avisa si el id no existe.
- Es invisible en GitHub, en los PDF, en la web y en la vista normal (todos quitan los comentarios).
- **Mismo pictograma en ES, EN, FR y PT, en todas las guías**: un test (`GuideStepPictosTest`) compara paso a paso
  el pictograma final de cada idioma con el de ES. Si al traducir una palabra clave salta en un idioma y no en el
  otro, fíjalo con el comentario. En FR y PT el apóstrofo separa palabras ("l'eau" = "l" + "eau",
  "n'utilisez pas d'eau": lo que va tras "pas" no cuenta).
- **Nunca el dibujo de lo que se prohíbe**: otro test falla si el pictograma de un paso solo aparece
  negado en su texto ("No le des agua" con `water`) o si un paso "No…"/sección ⚠️ No lleva agua, comida,
  medicinas, fuego, etc. Las excepciones revisadas a mano (condiciones como "Sin grifo: agua embotellada")
  están listadas en el test.
- Si dudas, `none`: un dibujo que confunde es peor que ninguno. Ojo con palabras de doble sentido
  ("boca" del tarro, "cabeza" del tornillo, "mano" de una partida, "nudo" de la madera) y con el agua que
  no es para beber (inundación, salmuera, agua de lavar): el pictograma `water` es un grifo de agua potable.
- Revisión: `GuideStepPictosTest` deja en `app/composeApp/build/reports/step-pictos/` `all-es.tsv` y
  `all-en.tsv` (cada paso de cada guía, su pictograma y por qué: `fijo`, `auto`, `no-sec`) y
  `es-en.tsv` (pasos cuyo pictograma difiere entre idiomas). Para fijar muchos a la vez,
  `node tools/pictos/set-step-pictos.mjs decisiones.json` (`[{"g": "agua/potabilizar.md", "n": 6, "p": "water"}]`,
  `n` = número de paso del volcado) escribe el comentario en el mismo paso de ES y EN.

## Revisión periódica (M8, 17 nov 2026)

Las recomendaciones de reanimación y primeros auxilios cambian: ERC y AHA
publican guías nuevas cada ~5 años (las vigentes son de **2025**; las próximas,
hacia **2030**) e ILCOR publica revisiones de la evidencia (CoSTR) cada año.

| Regla | Detalle |
|---|---|
| Qué guías lo llevan | Las que se basan en guías clínicas que se actualizan: hoy las de `primeros_auxilios` con ERC/AHA/RCUK (RCP, atragantamiento, ahogamiento, PLS, hemorragias, quemaduras, hipotermia, golpe de calor, shock, picaduras) |
| `guidelines` | La versión exacta de cada fuente: `ERC 2025`, `AHA 2025`, `RCUK 2025`, `WMS 2024`, `ILCOR CoSTR 2025`. Si una parte no cambió en la última edición, se dice: `ERC 2021 (sin cambios en 2025)` |
| `review_due` | Un año después de la última comprobación (ahora `2027-11`). Al revisar: mirar las CoSTR de ILCOR del año y si ha salido una edición nueva de ERC/AHA; actualizar el texto si hace falta y mover la fecha |
| Aviso | `node tools/build-content.mjs` lista las guías con `review_due` pasado (no es un warning: el contenido sigue siendo válido hasta que se revise). Un formato distinto de `AAAA-MM` sí da warning |
| Idiomas | Los dos campos van iguales en ES, EN, FR y PT (solo se traduce el texto entre paréntesis) |
