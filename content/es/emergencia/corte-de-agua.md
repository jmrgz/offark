---
id: emergencia-corte-de-agua
category: emergencia
type: guide
priority: P0
read_time: 2
title: Corte de agua
tags: [agua, corte, sin agua, reserva, aviso de hervir, sequía]
review: cross-checked
sources:
  - CDC — Make Water Safe During an Emergency (2026)
  - CDC — How to Find Clean Water in an Emergency (2026)
  - "OMS — Hand Hygiene: Why, How & When (2009)"
  - "Cruz Roja Americana — Flood Safety: llenar bañera y fregaderos; esa agua, solo para el váter y limpiar (consultado 2026)"
  - "Gobierno de Alberta — Water shortages: cubo de agua no potable para el váter (consultado 2026)"
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**Llena** botellas, ollas y bañera en cuanto avisen"
  - "Si el grifo **no es seguro**: ni beber, cocinar, dientes, hielo ni biberones"
  - "Reparte: **beber primero**, luego cocinar, luego higiene"
  - "Agua escondida: **termo**, cisterna (no la taza), hielo, conservas"
  - "Si dudas, **potabilízala**"
  - "**Nunca**: radiadores, piscina o agua con combustible o químicos"
---

# 🚱 Corte de agua

```decision
start: q1
nodes:
  q1: { ask: "¿Ya se ha cortado el agua?", yes: now, no: soon }
  now:  { result: "Sigue con los pasos de abajo." }
  soon: { result: "Te han avisado de un corte: prepárate antes.", guide: aviso-corte-de-agua }
```

## Ya

1. **Llena** botellas, ollas y la bañera **en cuanto** avisen del corte <!-- picto: water -->
   (la de la bañera, solo para limpiar y el váter).
2. Si dicen que el agua del grifo **no es segura**: no la uses para beber, <!-- picto: danger -->
   cocinar, lavar dientes, platos, manos, hielo ni biberones.
3. Reparte: **beber primero**, luego cocinar, luego higiene. <!-- picto: water -->
   Cuánta hace falta: [cuánta agua guardar](../agua/cuanta-guardar.md).

## Agua escondida en casa

| Sirve | Condición |
|---|---|
| **Termo / calentador** de agua | No el circuito de calefacción |
| **Cisterna** del váter (no la taza) | Clara y sin pastillas limpiadoras |
| **Cubitos de hielo** | Hechos con agua segura |
| Líquido de **conservas** de fruta y verdura | — |

Si dudas de ella, **potabilízala**: [potabilizar agua](../agua/potabilizar.md).

## Ahorrar

- Lávate las manos con poca agua y jabón, o gel con alcohol si no están
  sucias a la vista.
- Váter: tira de la cadena con un cubo de agua usada, no cada vez. <!-- picto: toilet -->

## ⚠️ No

- Beber agua de **radiadores o calderas** de calefacción.
- Beber agua de **piscina o spa** (sirve solo para limpiar).
- Usar agua con **combustible o químicos**: ni hervirla ni la lejía la
  arreglan.

➕ Más información en Packs: *Appropedia*.
