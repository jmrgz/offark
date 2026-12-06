# Traducciones FR y PT: pendiente de revisión

Francés (`fr`) y portugués (`pt`) se añadieron el **19 nov 2026** (rama `feat/idiomas-fr-pt`), traducidos desde el
español (fuente que manda) contrastando con el inglés. **Nadie nativo ni sanitario los ha revisado todavía.**

| Idioma | Variante | Por qué |
|---|---|---|
| `fr` | Francés de Francia, **vous** | Registro neutro habitual en instrucciones |
| `pt` | **Portugués de Brasil** (pt-BR), **você** | El repo ya usa pt-BR en Frases de emergencia (`data/frases-emergencia.json`), en la voz (`Speech.android.kt`, `PhrasesTool.kt`) y es la variante con más hablantes. Vale también en Portugal, pero suena brasileño (celular, ônibus, pen drive) |

Lo que falte en un idioma (guía, consejo, texto de esquema) sale **en inglés** (`ContentRepository.library`,
`translateSvg`). La estructura se vigila con `node tools/i18n/check-translation.mjs fr|pt` y `TranslationParityTest`;
el pictograma de cada paso, con `GuideStepPictosTest` (mismo pictograma que en ES en todos los pasos).

## 🩺 Pendiente de revisión por hablante nativo y profesional sanitario (prioridad alta)

Contenido médico y de primeros auxilios: se tradujo fielmente, sin añadir ni cambiar consejos, dosis ni tiempos,
pero **debe revisarlo un hablante nativo con formación sanitaria** antes de publicarlo en ese idioma.
Las mismas 24 guías en `content/fr/` y `content/pt/`:

| Carpeta | Guías |
|---|---|
| `primeros_auxilios/` | `ahogamiento`, `atragantamiento`, `convulsiones`, `fracturas-y-esguinces`, `golpe-de-calor`, `hemorragias`, `heridas`, `hipotermia`, `ojos`, `picaduras-mordeduras`, `posicion-lateral-seguridad`, `quemaduras`, `rcp-adulto`, `shock` |
| `salud/` | `diarrea-deshidratacion`, `dolor-dental`, `fiebre`, `medicacion-cronica`, `parto-de-emergencia` |
| `vulnerables/` | `bebes`, `discapacidad`, `embarazo`, `mayores` |
| `mascotas/` | `primeros-auxilios-mascotas` |
| Nuevas (23 nov 2026) | `salud/cuidar-a-un-enfermo`, `higiene/higiene-menstrual`, `higiene/higiene-bucal`, `higiene/mosquitos-moscas-y-ratas`, `agua/cloro-para-depositos`, `agua/pozos-y-manantiales` (dosis de lejía y señales de alarma) |

Además, en `content/<fr|pt>/tips.yaml`, los consejos de las categorías `primeros_auxilios` y `salud`.

Términos a confirmar (elegidos al traducir):

| ES | FR | PT | Nota |
|---|---|---|---|
| DEA | DAE | DEA | En Francia se dice DAE |
| ventilaciones de rescate | insufflations | ventilações | |
| boqueadas | gasps | arquejos / respiração agônica | |
| golpe de calor | coup de chaleur | insolação / intermação (según guía) | Unificar en PT |
| suero oral (SRO) | SRO / soluté de réhydratation orale | soro de reidratação oral (SRO) | |
| antiveneno | antivenin | soro antiofídico | |
| tiras adhesivas (puntos de papel) | bandelettes adhésives | tiras adesivas | Sin equivalente exacto |
| sepsis | septicémie | sepse | En FR clínico, "sepsis" es más actual |
| tirita | pansement adhésif | curativo adesivo | |
| cabestrillo | écharpe | tipoia | |

## 📋 Revisión nativa normal (prioridad media)

| Qué | Dónde | Ojo con |
|---|---|---|
| Resto de guías (141 por idioma) | `content/fr/`, `content/pt/` | Primero `emergencia/` y `evacuacion/` (P0). Los títulos de otras guías citados en cursiva no siempre coinciden con el título real de esa guía |
| Consejos | `content/<fr|pt>/tips.yaml` | |
| Textos de la app | `app/composeApp/src/commonMain/composeResources/values-fr|pt/`, `app/composeApp/src/androidMain/res/values-fr|pt/` | Botones cortos que quepan; «Tableau blanc» / «Quadro branco» (Pizarra) frente a «Tableau d'annonces» / «Mural de avisos» (Tablón) |
| Guías de uso de la app | `content/<fr|pt>/usar_offark/` | Los nombres de botones deben coincidir con los textos de la app |
| Textos de los esquemas | `content/_assets/**/*.i18n.yaml` (`fr:`, `pt:`) | Que quepan en el dibujo (algunos son más largos que en ES) |
| Nombres de categorías | `i18n/categories.fr.yaml`, `i18n/categories.pt.yaml` | |
| Sinónimos de la búsqueda | `data/ia-sinonimos.yaml` (`fr:`, `pt:`) | Sin conjunto de evaluación FR/PT todavía (`docs/ia/preguntas-eval.yaml` es ES/EN) |
| Palabras de los pictogramas por paso | `data/pictogramas.json` → `guide_steps` (`fr`, `pt`) | Negaciones francesas (`ne … pas`, `n'`) |
| Adaptaciones locales | `preparacion/documentos-importantes` y otras | DNI → carte d'identité / RG; tarjeta sanitaria → carte Vitale / cartão do SUS; juegos y cuentos con su nombre local |

## Fuera de esta traducción

- **Búsqueda en las bibliotecas ZIM** (`zim/ZimTextAnalysis.kt`): FR/PT siguen sin raíces (solo plegado), como antes;
  cambiarlo obliga a rehacer los índices ya preparados.
- Textos de datos que solo existen en ES/EN y salen en inglés: números y notas de emergencia por país, radios de
  emergencia, nombres de la lista de lugares del mapa y de las estrellas, ejemplo de la ficha médica, instrucciones de
  la página para compartir OffArk.
