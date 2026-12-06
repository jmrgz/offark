# i18n — textos de la interfaz

| Archivo | Contenido |
|---|---|
| `ui.<idioma>.yaml` | Textos de la app (menús, botones, avisos) |
| `categories.<idioma>.yaml` | Nombres e iconos de las categorías |

Las guías se traducen en `content/<idioma>/` y los esquemas en
`content/_assets/**/<nombre>.i18n.yaml`.

**Idiomas:** `es` (fuente), `en` (v1) · `fr`, `pt` (pt-BR, 19 nov 2026, pendientes de revisión: [docs/I18N_REVISION.md](../docs/I18N_REVISION.md)).
Los textos de la app viven en `app/composeApp/src/commonMain/composeResources/values-<idioma>/` (y
`app/composeApp/src/androidMain/res/values-<idioma>/` las notificaciones); los `ui.<idioma>.yaml` no se usan.
Comprobar una traducción: `node tools/i18n/check-translation.mjs <idioma>` (y `TranslationParityTest`).
**Fallback:** si falta una clave o una guía en un idioma → `en`.
**RTL:** la interfaz no debe asumir izquierda→derecha (preparado para `ar`).
