# Paquetes imprimibles (F41)

Genera PDFs A4 listos para imprimir a partir de las guías de `content/`.
Sin dependencias npm: Node ≥ 18 + Microsoft Edge o Google Chrome en modo headless.

```
node tools/print/build-pdfs.mjs                      # todo, ES y EN
node tools/print/build-pdfs.mjs --lang es            # solo un idioma
node tools/print/build-pdfs.mjs --lang en --category agua   # solo el PDF de una categoría
node tools/print/build-pdfs.mjs --only cards         # categories | cards | full
node tools/print/build-pdfs.mjs --concurrency 4 --out print-out
```

Salida en `print-out/` (ignorado por git):

| Archivo | Contenido |
|---|---|
| `print-out/<lang>/offark-<lang>-<categoría>.pdf` | Portada con aviso general, índice con páginas y una guía por página nueva |
| `print-out/<lang>/offark-<lang>-tarjetas-bolsillo.pdf` / `-pocket-cards.pdf` | Una tarjeta de 85 × 54 mm por guía P0 (10 por hoja, con marcas de corte) |
| `print-out/<lang>/offark-<lang>-guia-completa.pdf` / `-complete-guide.pdf` | Todas las guías, índice por categorías a dos columnas |
| `print-out/AtkinsonHyperlegible-OFL.txt` | Licencia de la tipografía (acompaña a los PDF si se distribuyen) |
| `print-out/report.json` | Páginas, tamaños y tarjetas omitidas (con motivo) |
| `print-out/.work/`, `.cache/` | HTML intermedio (útil para depurar) y caché de recuento de páginas |

## Cómo se representa cada pieza

| En la app | En papel |
|---|---|
| Esquema SVG | Imagen vectorial con los textos `data-i18n` traducidos (igual que la app) |
| Checklist `- [ ]` | Casillas ☐ vacías |
| ```` ```calculator ```` | Fórmula legible + recuadro "Calcula tus números" en blanco; la tabla de ejemplo de la guía se imprime tal cual |
| ```` ```decision ```` | Árbol sí/no como lista anidada; los resultados citan la guía y su página |
| ```` ```form ```` | Campos en blanco con líneas; secciones `repeat` salen 2–3 veces |
| `[texto](tool:…)` | "(herramienta en la app: texto)" |
| `[texto](otra-guia.md)` | Texto + "(p. N)" si la guía está en el mismo PDF |
| `sources`, `review` | Al final de cada guía |

Tarjetas de bolsillo: si la guía tiene `card:` en el front matter (lista de 3–6
pasos muy cortos, ≤ 90 caracteres, se admite `**negrita**`; entrecomilla los que
lleven ": "), se usan esos pasos tal cual, sea cual sea la prioridad o el tipo
(salvo formularios `template`). Si no, pasos = primera lista numerada de la guía
(o, si no hay, los títulos `## 1. …`), máximo 6 y recortados a la primera frase,
solo para guías P0 de tipo `guide`. Las omitidas (sin pasos, formularios o que no
caben a 5,4 pt) se listan en consola y en `report.json`. Los `card:` se escriben
a partir del propio texto de la guía (nada nuevo, sin teléfonos), en ES y EN con el
mismo sentido; la app ignora esta clave.

```yaml
card:
  - "No respira normal: **centro del pecho, 5–6 cm, 100–120/min**"
  - "**30 compresiones + 2 ventilaciones**, o solo compresiones sin parar"
```

## Cómo funciona

1. Lee las guías con las mismas reglas que `tools/build-content.mjs` (front matter,
   orden por categoría → prioridad → título, `_archive` ignorado) y `tools/lib/mini-yaml.mjs`.
2. Markdown → HTML con un renderizador propio (`lib/markdown.mjs`) y estilos `print.css`
   (paleta de `brand/tokens.json`, usada con moderación; todo se lee en blanco y negro).
3. Tipografía Atkinson Hyperlegible desde `app/composeApp/src/commonMain/composeResources/font/`
   (si falta, usa la fuente del sistema y avisa).
4. Pasada de medida: cada guía se imprime sola para contar páginas (en paralelo, con
   caché por hash) y así el índice lleva números de página reales. Si el PDF final no
   coincide con lo previsto, avisa.
5. Edge/Chrome headless `--print-to-pdf` (números de página con `@page` margin boxes,
   Chrome/Edge ≥ 131). Para forzar un navegador: `OFFARK_BROWSER=<ruta>`.

Comprobar a ojo: `magick -density 80 "print-out/es/offark-es-agua.pdf[2]" pagina.png`.

## Limitaciones conocidas

- Emojis de títulos y categorías salen en color (Segoe UI Emoji); en B/N quedan en gris.
- El índice da por hecho que cada guía pagina igual sola que dentro del libro (cierto
  porque cada guía empieza en página nueva); un aviso lo detecta si no.
- Las tarjetas se imprimen a una cara; no hay reverso.
- Primera ejecución completa (ES + EN, caché vacía): ~10 min, porque cada guía se mide
  dos veces (con marcadores y con los números de página reales). Con caché: ~2 min.
  Cambiar `print.css` invalida la caché.
- Cualquier elemento más ancho que la página hace que Chrome encoja **todo** el PDF y
  descuadra el índice; el aviso "TOC assumed N" lo delata.
