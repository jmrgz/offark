---
id: agua-cloro-para-depositos
category: agua
type: guide
priority: P1
read_time: 3
title: Lejía para garrafas, bidones y depósitos
tags: [agua, lejía, cloro, depósito, bidón, garrafa, dosis, hipoclorito, calculadora]
review: cross-checked
sources:
  - CDC — Making Water Safe in an Emergency, tabla de lejía 5–9 % (consultado 2026)
  - EPA — Emergency Disinfection of Drinking Water (consultado 2026)
  - CDC — Creating and Storing an Emergency Water Supply, desinfectar envases (consultado 2026)
card:
  - "Lejía **sin perfume ni detergente**, mejor apta para agua de bebida"
  - "5–6 %: **2,5 ml por 20 L** · **25 ml por bidón de 200 L**"
  - "Agua turbia, de color o muy fría: **el doble**"
  - "Remueve y espera **30 min**: debe oler un poco a cloro"
  - "No huele: repite la dosis y espera **15 min** más"
  - "Envases: 1 cucharadita de lejía en 1 L de agua, agita y vacía"
---

# 💧 Lejía para garrafas, bidones y depósitos

Para tratar **mucha agua a la vez**: una garrafa de 20 L, un bidón o el <!-- picto: water -->
depósito de la casa. Para un vaso o una botella, mira [Potabilizar agua](potabilizar.md).

## 1. Qué lejía

- **Sin perfume, sin detergente** y sin "con lejía" ni "gel": solo hipoclorito <!-- picto: none -->
  de sodio. Mejor si la etiqueta dice **apta para desinfección de agua de bebida**.
- Mira el **%** en la etiqueta (o "g/L de cloro activo": 50 g/L ≈ 5 %). <!-- picto: none -->
- La lejía **pierde fuerza** con los meses y con el calor. Si es vieja, fíate <!-- picto: none -->
  del olor (paso 3).

## 2. Cuánta

| Agua | Lejía 5–6 % | Lejía ~8 % |
|---|---|---|
| 1 L | 2 gotas | 2 gotas |
| 5 L | 0,6 ml (≈ 12 gotas) | 0,45 ml (≈ 9 gotas) |
| 10 L | 1,3 ml (≈ 25 gotas) | 0,9 ml (≈ 18 gotas) |
| 20 L (garrafa) | **2,5 ml** (½ cucharadita) | 1,8 ml |
| 100 L | 13 ml (≈ 1 cucharada) | 9 ml |
| 200 L (bidón) | **25 ml** | 18 ml |
| 1.000 L (depósito) | **130 ml** (≈ ½ vaso) | 90 ml |

**Agua turbia, de color o muy fría: pon el doble.** Si está turbia, déjala <!-- picto: none -->
reposar y cuélala antes.

```calculator
id: lejia-deposito-ml
inputs:
  - key: litros
    label: Agua a tratar (L)
    default: 20
    min: 1
  - key: pct
    label: Lejía (% de la etiqueta)
    default: 5
    min: 1
    max: 15
    step: 0.5
  - key: turbia
    label: "Agua clara = 1 · turbia o fría = 2"
    default: 1
    min: 1
    max: 2
formula: litros * 0.7 / pct * turbia
output:
  key: ml
  label: Lejía a añadir
  unit: ml
  decimals: 1
```

## 3. Cómo

1. Echa la lejía y **remueve** bien (o agita la garrafa cerrada). <!-- picto: none -->
2. Espera **30 minutos** tapado. <!-- picto: time -->
3. Huele: debe notarse **un poco a cloro**. <!-- picto: none -->
4. **No huele**: pon otra dosis igual y espera **15 minutos** más. <!-- picto: time -->
5. Sabe demasiado a cloro: pásala de un recipiente limpio a otro varias veces <!-- picto: none -->
   y déjala destapada unas horas.

🧰 [Temporizador: 30 min](tool:temporizador?min=30&label=Lej%C3%ADa) <!-- picto: time -->

## 4. Desinfectar los envases antes de llenarlos

1. Lava el envase y el tapón con agua y jabón, y aclara. <!-- picto: wash -->
2. Pon **1 cucharadita (5 ml) de lejía en 1 L de agua** dentro, tapa y agita <!-- picto: none -->
   para que moje todo por dentro.
3. Espera **30 segundos**, vacíalo y deja que se seque al aire (o aclara con <!-- picto: none -->
   agua ya potable).

Para guardar el agua tratada: [Almacenar agua](almacenar-agua.md). <!-- picto: water -->

## 5. Si solo tienes cloro en gránulos (hipoclorito de calcio)

Es **muy concentrado**: primero se hace una **solución madre**. <!-- picto: none -->

1. Al aire libre, con gafas: **1 cucharadita colmada (unos 7 g)** en
   **7,5 L de agua**. Remueve hasta que se disuelva. <!-- picto: goggles -->
2. Para potabilizar: **1 parte de solución madre por 100 de agua** <!-- picto: none -->
   (un vaso de 250 ml para 25 L). Espera 30 minutos, como con la lejía.
3. Guarda la solución madre tapada, a oscuras, rotulada y lejos de niños. <!-- picto: none -->

## ⚠️ No

- No uses lejía con **perfume, detergente** ni "multiusos", ni **pastillas de <!-- picto: none -->
  piscina** (llevan estabilizantes y otros productos).
- No eches los gránulos **secos** directamente al depósito ni los mezcles con <!-- picto: none -->
  ácidos, amoníaco u otros productos: ver [Químicos que no se mezclan](../higiene/quimicos-que-no-se-mezclan.md).
- La lejía **no quita** gasolina, químicos ni metales.
- No pongas "un chorrito a ojo": demasiado poca no desinfecta, y demasiada <!-- picto: none -->
  hace daño.
