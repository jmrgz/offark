# Licencias del catálogo de Mi kit: decisión (C3)

> **Aplicado el 18 nov 2026: opción B** para todos los marcados. El propietario
> confirmó además que son redundantes con las guías de la propia app (nudos,
> agua, comida, emergencias). En `catalog/manifest.yaml` tienen `profiles: []`,
> `optional: true`, `third_party: true` y `license_note` (ya no hay
> `proposed_profiles`). La app los ofrece en "Preparar Mi kit" → Avanzado →
> **"Contenido de terceros"**, con su nota de licencia y el aviso de que son solo
> para uso propio. Nada de esto es asesoramiento jurídico.

Revisión de licencias: 18 nov 2026 (detalle en el comentario de cabecera de
`catalog/manifest.yaml`). Propuesta: 17 nov 2026.

## Resumen

| Elemento (`id`) | ZIM | Perfiles antes del 18 nov | Problema | Recomendación (aplicada: B) |
|---|---|---|---|---|
| `medlineplus_es` | `medlineplus.gov_es_all` | esencial, completo, total | Mezcla texto federal (dominio público) con la enciclopedia A.D.A.M. (© Ebix) y fichas ASHP (©) | **B** |
| `post_disaster_en` | `zimgit-post-disaster_en` | esencial, completo, total | 108 PDF sin licencia, con libros comerciales (SAS Survival Handbook, Foxfire, Hesperian…) | **B** (riesgo más alto) |
| `knots_en` | `zimgit-knots_en` | esencial, completo, total | Libros "All rights reserved" | **B** |
| `water_en` | `zimgit-water_en` | esencial, completo, total | 3 de 7 PDF libres (EPA, USGS, SODIS); el resto sin licencia | **B** |
| `food_prep_en` | `zimgit-food-preparation_en` | esencial, completo, total | 17 PDF de terceros (BSA, Agromisa…) | **B** |
| `lowtech_mul` | `solar.lowtechmagazine.com_mul_all` | total | "© Kris De Decker", sin licencia abierta | **B** (+ C si se quiere en perfiles) |
| `ifixit_es` | `ifixit_es_all` | completo, total | CC BY-NC-SA 3.0: libre, pero **no comercial** | Mantener; **nunca** en pendrives vendidos |
| `khanacademy_es/en` (nuevo) | `khanacademy_*_all` | ninguno | CC BY-NC-SA 3.0 (no comercial), 160–180 GB | Ya añadido como opcional |

Que Kiwix aloje un ZIM **no** da permiso para copiarlo en pendrives de terceros:
ninguno de los marcados trae campo `License` en sus metadatos.

## Opciones por elemento

| Opción | Qué significa | A favor | En contra |
|---|---|---|---|
| **A. Quitar** | Se borra del catálogo | Cero riesgo | Se pierde contenido útil (agua, nudos) que el usuario sí puede descargar para sí |
| **B. Opcional, lo descarga el usuario** | Fuera de todos los perfiles; el usuario lo añade a mano en "Preparar Mi kit" y se descarga **directamente de Kiwix a su móvil**. Etiqueta clara "Contenido de terceros, licencia propia". Nunca en pendrives ya hechos o vendidos | El usuario conserva el acceso (uso personal, como cualquier descarga de Kiwix); OffArk no redistribuye nada | El perfil `esencial` pierde agua, nudos y supervivencia en inglés (las guías propias de OffArk cubren lo básico) |
| **C. Pedir permiso** | Escribir al titular | Podría quedar dentro de los perfiles | Lento; solo viable con un titular claro (Low-tech Magazine: solar@lowtechmagazine.com). Imposible para las recopilaciones zimgit (decenas de titulares) |
| **D. Sustituir** | Buscar equivalentes libres | Mantiene el perfil completo | Trabajo de curación; ver sustitutos abajo |

## Recomendación por defecto

1. **B para todos los marcados.** Fuera de los perfiles, opcionales, elegidos
   por el usuario y etiquetados como contenido de terceros.
2. **Nunca** en un pendrive ya hecho, regalado en serie o vendido. Esto vale
   también para todo lo no comercial (`ifixit_es`, Khan Academy).
3. **C solo para Low-tech Magazine**, si se quiere en `total`.
4. **D a medio plazo** para recuperar contenido en `esencial`:
   - Agua: los 3 PDF libres de `zimgit-water_en` (EPA, USGS, SODIS) se pueden
     enlazar por separado o empaquetar en un ZIM propio.
   - Medicina en español: `wikipedia_es_medicine_maxi` ya está en `esencial`.
   - Medicina en inglés: `wikipedia_en_medicine_maxi` y `mdwiki_en_all_maxi`
     (CC BY-SA), añadidos en `completo` y `total`.

### Cómo se aplicó (18 nov 2026)

Hecho: `profiles: []` y sin `proposed_profiles` en las seis entradas;
`KitPlanAndSourcesTest` actualizado (la primera tarea de `esencial` es ahora el
APK de OffArk; `thirdPartyContentIsOptionalAndInNoProfile`); la app lee
`optional`, `third_party` y `license_note` y los muestra en Avanzado. Tamaños con
español + inglés: Esencial 3,3 GB (antes 5,9), Completo 34,0 GB, Total 69,0 GB.
Pendiente: que el builder del PC se niegue a copiar `third_party: true` sin una
opción explícita (`--personal-use`).

Pasos originales de la propuesta:

En `catalog/manifest.yaml`, en cada entrada con `proposed_profiles`:

```yaml
profiles: [esencial, completo, total]  →  profiles: []
```

y borrar `proposed_profiles`. Después:

- `KitPlanAndSourcesTest` (app, Kotlin) espera que `water_en` y `knots_en` sean
  las primeras tareas de `esencial` (son `critical`) y que `lowtech_mul` esté en
  `total`: hay que actualizar esas aserciones (líneas ~45, ~53, ~68 y ~74).
- La app debería mostrar `license_note` y la marca `third_party` en
  "Preparar Mi kit" (hoy ignora esos campos: `ignoreUnknownKeys`).
- El builder de PC (`builder/`) debería negarse a copiar `third_party: true`
  salvo con una opción explícita del tipo `--personal-use`.
- Las guías siguen enlazando a esos ZIM con `usb:`; si el usuario no los tiene,
  comprobar que la app lo muestra como no disponible sin romper nada. Las guías con
  `medlineplus.gov_es_all` también enlazan a `wikipedia_es_medicine_maxi`.

## Nuevas bibliotecas añadidas (F27)

Comprobadas en download.kiwix.org y library.kiwix.org (17 nov 2026). Perfiles al día del 29 nov 2026:
el perfil `total` se unió a `completo` y `gutenberg_en_tech`, que solo iba en `total`, es opcional
(libre, no `third_party`); las novelas van en el pack aparte de Ocio (`ocio`).

| `id` | ZIM | Tamaño | Licencia | Perfiles |
|---|---|---|---|---|
| `gutenberg_es` | `gutenberg_es_all` | 1,8 GB | Dominio público en EE. UU. | ocio |
| `gutenberg_en_agri` | `gutenberg_en_lcc-s` (agricultura) | 4,5 GB | Dominio público en EE. UU. | completo |
| `gutenberg_en_tech` | `gutenberg_en_lcc-t` (tecnología) | 12,9 GB | Dominio público en EE. UU. | opcional |
| `gutenberg_en_fiction` | `gutenberg_en_lcc-pz` (novela e infantil) | 19,3 GB | Dominio público en EE. UU. | ocio |
| `vikidia_es` | `vikidia_es_all_maxi` | 0,13 GB | CC BY-SA 3.0 | completo |
| `vikidia_en` | `vikidia_en_all_maxi` | 0,08 GB | CC BY-SA 3.0 | completo |
| `wikipedia_en_simple` | `wikipedia_en-simple_all_mini` | 0,53 GB | CC BY-SA 4.0 | completo |
| `wikipedia_es_mini` | `wikipedia_es_all_mini` | 4,1 GB | CC BY-SA 4.0 | opcional |
| `wikipedia_en_med` | `wikipedia_en_medicine_maxi` | 1,9 GB | CC BY-SA 4.0 | esencial, completo |
| `mdwiki_en` | `mdwiki_en_all_maxi` | 2,3 GB | CC BY-SA (versión sin confirmar en mdwiki.org) | completo |
| `khanacademy_es` / `_en` | `khanacademy_*_all` | 161 / 180 GB | CC BY-NC-SA 3.0 | opcional, `third_party` |

Notas:

- **Project Gutenberg**: los textos son de dominio público **en EE. UU.**. En
  otros países depende de la fecha de muerte del autor (España: 80 años si murió
  antes del 7 dic 1987, 70 si después). Para uso personal no hay problema; para
  pendrives distribuidos fuera de EE. UU., revisarlo. La marca "Project
  Gutenberg" tiene condiciones propias si se redistribuyen sus ficheros con la
  cabecera de la licencia PG: no usar la marca para promocionar OffArk.
- **WikEM** ya no está en el catálogo de Kiwix. "WikiMed" de Kiwix son
  precisamente `wikipedia_*_medicine` y `mdwiki`.
- **MDWiki**: se elige `maxi` porque no lleva vídeos (algunos vídeos de MDWiki
  están bajo licencias NC/ND en un sitio aparte).
- **Khan Academy / Kolibri**: CC BY-NC-SA → no comercial. Además los ZIM son de
  2023 y enormes. Kolibri no tiene ZIM: necesitaría su propia app (descartado
  por ahora).

## Supervivencia libre (17 dic 2026)

Biblioteca nuestra en varios idiomas (`supervivencia_mul`, `lang: mul`: entra con cualquier idioma elegido;
perfiles Esencial y Completo). Se monta con `python -I tools/campo/build.py tools/campo/supervivencia.json`:
PDF sin cambios, cada uno con su licencia, dónde consta y su crédito (página «Créditos y licencias»).

| Obra | Idioma | Licencia | Dónde consta |
|---|---|---|---|
| FEMA «¿Está preparado?» / «Are You Ready?» (P-2064, 2020) | ES / EN | Dominio público (obra federal) | fema.gov, Website Information |
| FM 21-76 Survival (1992, edición MCRP 3-02F) | EN | Dominio público (obra federal) | §105; esta copia no trae la hoja de distribución |
| FM 21-76-1 Survival, Evasion and Recovery (1999) | EN | Dominio público, difusión pública | portada |
| AFH 10-644 SERE Operations (2017) | EN | Dominio público, sin restricciones | p. 1 |
| FM 4-25.11 First Aid (2002, C1 2004) | EN | Dominio público, difusión pública | p. 1 |
| FM 5-125 Rigging (1995, C1 2001) | EN | Dominio público, difusión pública | p. 1 |
| Kephart, Camping and Woodcraft 1-2 (1916-17) | EN | Dominio público (EE. UU. y UE: autor † 1931) | fecha y autor |

Rechazadas: FM 3-05.70 (2002, distribución restringida), AFM 64-5 (copias con material con copyright),
OMS/OPS (no comercial), Practical Action (todos los derechos reservados). Sin verificar: guías de
México, Chile, Colombia y Uruguay. Las copias de irp.fas.org piden un reto de Cloudflare: se usan las
mismas ediciones de archive.org (sha256 fijado en la lista).

El traductor de la app traduce el texto de estos PDF al leerlos: en una biblioteca `mul`, cada documento
lleva su idioma en `database.js` (`"lg": "spa" | "eng"`).

## Música y audio libres (propuesta, F28)

Kiwix no publica ZIM de música. Fuentes que podrían ir en Mi kit como carpeta
`docs/musica/` (MP3/OGG + PDF de partituras), **solo con licencia clara pista a pista**:

| Fuente | Qué | Licencia | Comentario |
|---|---|---|---|
| Wikimedia Commons — categoría de audio de Musopen | Grabaciones de música clásica | Dominio público (cedidas por Musopen) o CC BY/BY-SA según el fichero | Usar Commons y no musopen.org: en Commons cada fichero tiene su licencia verificada |
| Musopen (musopen.org) | Grabaciones y partituras | **Variable**: parte dominio público, parte Creative Commons, y los materiales del propio sitio con copyright | Revisar fichero a fichero; descartar cualquier NC/ND |
| Mutopia Project (mutopiaproject.org) | Partituras de dominio público (LilyPond/PDF) | Dominio público, CC BY o CC BY-SA según la obra | Licencia indicada en cada partitura |
| LibriVox (librivox.org) | Audiolibros leídos por voluntarios, incluidos poemas y canciones | Grabaciones en dominio público | Buen complemento a Gutenberg para quien no puede leer |
| Cancioneros tradicionales | Letras de canciones populares | Dominio público si son anónimas y tradicionales | Comprobar que la versión (letra y arreglo) no sea de un autor moderno |

Recomendación: empezar por una selección pequeña (< 200 MB) de Commons +
LibriVox, con un `LICENSES.txt` que liste licencia y autor de cada fichero.

## Relieve del mapa (F5, 19 nov 2026)

Las sombras de los montes y las curvas de nivel salen de un recorte por zona de
**Mapterhorn** (`https://download.mapterhorn.com/planet.pmtiles`, réplica oficial
`https://data.source.coop/mapterhorn/mapterhorn/planet.pmtiles`): elevación en teselas WebP
sin pérdida (codificación *terrarium*), z0–12. Se guarda como
`maps/<zona>-relieve_<fecha>.pmtiles` (elemento del catálogo `maps_relief`, en ningún perfil:
solo si el usuario lo pide).

| Pieza | Licencia | Qué exige |
|---|---|---|
| Código de Mapterhorn (no se usa ni se copia: solo sus datos) | BSD-3-Clause | — |
| Datos en todo el mundo: **Copernicus DEM GLO-30** (© DLR e.V. 2010-2014 y © Airbus Defence and Space GmbH 2014-2018, proporcionado bajo COPERNICUS por la Unión Europea y la ESA) | Licencia Copernicus completa, libre y abierta | Uso y redistribución libres, con atribución |
| España: **MDT02 / MDT05 / MDT50 del IGN-CNIG** (scne.es) | CC BY 4.0 | Atribución |
| Otros países (según la zona): modelos nacionales | CC BY 4.0, CC0, OGL, Licence Ouverte, Datenlizenz Deutschland, dominio público (EE. UU.)… | Atribución en la mayoría |

Lista completa por fuente: `https://download.mapterhorn.com/attribution.json` (revisada el
19 nov 2026: todas abiertas, ninguna "no comercial" ni "sin obras derivadas"). Cómo se cumple:
- En el mapa, mientras el relieve se dibuja, se ve "Relieve: Mapterhorn · Copernicus GLO-30 · IGN"
  debajo de "© OpenStreetMap contributors"; también en la pantalla de descarga.
- El manifiesto del kit y el índice de zonas guardan la licencia (`ReliefData.LICENSE`).
- `NOTICE` lo cita. Las curvas de nivel se calculan en el móvil (obra derivada permitida por
  todas esas licencias); no se redistribuyen aparte.

## Lista de zonas del mapa (18 nov 2026)

La lista del mundo de "Descargar mapa" y de "Preparar Mi kit" → Mapas
(`app/composeApp/src/commonMain/composeResources/files/maps/places.json`) sale de
**Natural Earth** 1:10m (países, regiones de primer nivel y ciudades), que es de
**dominio público**: no hace falta permiso ni atribución (se cita igualmente en
`NOTICE`). Solo se guardan nombres, cajas y una estimación de tamaño propia; ninguna
geometría. Se regenera con `tools/maps/make-places.mjs` (instrucciones y fuente en
su cabecera). Los mapas que se descargan siguen siendo © OpenStreetMap (ODbL 1.0).
