---
id: huerto_animales-cultivos-caloricos
category: huerto_animales
type: calculator
priority: P2
read_time: 3
title: Cultivos que dan calorías
tags: [huerto, calorías, kcal, patata, boniato, judías, maíz, calabaza, superficie, calculadora]
review: sourced
sources:
  - "FAO — FAOSTAT, rendimientos medios mundiales 2024 (vía Our World in Data): patata 22,9 t/ha, maíz 5,8 t/ha, judía seca 0,9 t/ha"
  - Mississippi State University Extension — Vegetable Gardens, Planting Guide (cosecha media por 30 m de fila y días a cosecha) (consultado 2026)
  - "Iowa State University Extension — All About Beans (judía seca: 70–110 días) (consultado 2026)"
  - Mississippi State University Extension — Sweet potatoes (filas a 90–120 cm) y P2905 Growing pumpkins (filas a 1,2–2,4 m) (consultado 2026)
  - Michigan State University Extension — Are we interpreting corn hybrid maturity ratings correctly? (días reales hasta madurez del grano) (consultado 2026)
  - USDA — FoodData Central (kcal por 100 g en crudo)
  - "Proyecto Esfera — Manual Esfera (2018): 2.100 kcal por persona y día"
usb:
  - zim: offark_campo_es#files/inta-manual-cultivos.pdf
  - zim: appropedia_en_all_maxi
---

# 🥔 Cultivos que dan calorías

Lechugas y tomates dan vitaminas, pero **no alimentan**. Si el huerto tiene que <!-- picto: food -->
dar de comer, planta sobre todo **patata, boniato, maíz, judía seca y calabaza**.

## 1. Comparativa

| Cultivo | kg por m² (media) | kcal por 100 g | **kcal por m²** | Días a cosecha |
|---|---|---|---|---|
| **Patata** | ~2,3 | 77 | **~1.750** | ~100 (tempranas 70–90) |
| **Maíz** (grano seco) | ~0,6 | 365 | **~2.100** | ~120–145 |
| **Boniato** | ~1,5 | 86 | **~1.300** | ~120 |
| **Calabaza** de invierno | ~0,8 | ~45 | **~350** | ~90 |
| **Judía seca** | ~0,1 | 347 | **~300** | 70–110 |

Boniato y calabaza: cosecha por fila de Mississippi State, con filas a ~1 m <!-- picto: none -->
(boniato) y ~1,8 m (calabaza). El maíz para grano tarda más que el dulce: hasta
que el grano madura en la planta.

- Son **medias mundiales**, con abono y riego. En un huerto sin abonos, con <!-- picto: none -->
  plagas o poca agua, cuenta con **la mitad o menos**.
- La **patata** da mucha energía **en poco tiempo**: es la apuesta más segura.
- La **judía** da pocas calorías por m², pero aporta **proteína** y mejora la
  tierra. Combínala con maíz o patata.
- La calabaza y el boniato **se guardan meses** sin nevera
  ([Conservar la cosecha](conservar-cosecha.md)).

## 2. Calculadora: superficie necesaria

```calculator
id: huerto-m2-calorias
inputs:
  - key: personas
    label: Personas
    default: 1
    min: 1
  - key: parte
    label: "% de las calorías que dará el huerto"
    default: 50
    min: 5
    max: 100
    step: 5
    hint: "El resto, de la despensa, animales, etc."
  - key: kcal_m2
    label: kcal por m² y año
    default: 1000
    min: 200
    step: 100
    hint: "1.000 = prudente para huerto casero con patata y maíz. Ver tabla."
constants:
  kcal_persona_ano: 766500
formula: ceil(personas * kcal_persona_ano * parte / 100 / kcal_m2)
output:
  key: m2
  label: Superficie cultivada
  unit: m²
```

Cuenta: **2.100 kcal × 365 días** por persona (norma Esfera), una cosecha al año.

| Personas | 50 % de las calorías | 100 % de las calorías |
|---|---|---|
| 1 | **~380 m²** | ~770 m² |
| 2 | ~770 m² | ~1.530 m² |
| 4 | ~1.530 m² | ~3.070 m² |

Es **mucho terreno** y mucho trabajo. Empieza pequeño y ve ampliando.

## 3. Consejos

1. Siembra en su época ([Calendario de siembra](calendario-siembra.md)). <!-- picto: plant -->
2. Abona con **compost** ([Compost](compost.md)): dobla fácilmente la cosecha.
3. Guarda **semilla** de lo mejor ([Guardar semillas](guardar-semillas.md)).
4. Si el maíz es tu base, cómelo con **judías** y otros alimentos: el maíz solo
   causa carencias (pelagra).

## ⚠️ No

- Comer partes **verdes** de la patata, ni sus hojas o frutos.
- Contar con la cosecha **antes de tenerla**: granizo, plagas o sequía pueden
  arruinarla. Mantén la despensa.
- Comer judías secas **crudas o poco cocidas**: hiérvelas bien.

Más: [Cultivar patatas](patatas.md) · [Trigo y otros cereales](trigo-y-cereales.md) · [Empezar un huerto](empezar-huerto.md) · [Raciones](../comida/raciones.md).

➕ Más información en Packs: *Appropedia*.
