# OffArk

Sistema offline completo: **app Android ligera** + **repo** para crear un
pendrive con lo más útil del mundo cuando no hay internet.

| Capa | Dónde vive | Qué contiene |
|---|---|---|
| **Guías rápidas** | Dentro de la app (pocos MB) | Paso a paso, esquemas, checklists, calculadoras. Funcionan sin pendrive |
| **Información extendida** | Pendrive (GB) | Wikipedia, medicina, reparaciones, manuales, mapas, IA local |

**Idiomas:** español, inglés, francés y portugués (Brasil). FR y PT, pendientes de revisión nativa: ver [I18N_REVISION](docs/I18N_REVISION.md).

## Estructura

```
content/<idioma>/<categoría>/*.md   guías rápidas (fuente única)
content/_assets/                    esquemas SVG compartidos entre idiomas
catalog/manifest.yaml               catálogo del contenido extendido (USB)
builder/                            crea el pendrive desde PC
app/                                app Android (Kotlin)
native/                             motor de traducción (se compila aparte; la app usa la .so ya hecha)
tools/                              scripts que generan contenido, mapas, pictogramas y catálogo
i18n/                               textos de la interfaz
docs/                               arquitectura, taxonomía y formato
```

Documentación: [arquitectura](docs/ARQUITECTURA.md) ·
[contenido y taxonomía](docs/CONTENIDO.md) ·
[aviso legal y privacidad (borrador)](docs/AVISO_LEGAL.md) ·
[licencias del catálogo](docs/LICENCIAS_CATALOGO.md)

> ⚠️ Las guías no sustituyen formación ni atención profesional. El contenido
> médico no lo revisa personal sanitario: se contrasta con fuentes oficiales
> (ERC, AHA, OMS, NHS, CDC, Cruz Roja) y lleva avisos. Ver [backlog](docs/BACKLOG.md).

## Licencia

| Qué | Licencia |
|---|---|
| Código (`app/`, `tools/`, `builder/`…) | [Apache-2.0](LICENSE) |
| Guías, consejos, frases, datos y esquemas (`content/`, `data/`, `i18n/`) | [CC BY-SA 4.0](LICENSE-content) |
| Componentes de terceros (fuente, iconos, pictogramas, mapas, lector ZIM, motor de traducción…) | Ver [NOTICE](NOTICE) |
| Contenido del pendrive (ZIM, mapas, APK, modelos) | El de cada elemento, ver `catalog/manifest.yaml` |

Las licencias no cubren el nombre "OffArk" ni su logo: no los uses en
productos derivados.
