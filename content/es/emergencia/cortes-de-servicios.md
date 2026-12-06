---
id: emergencia-cortes-de-servicios
category: emergencia
type: decision
priority: P0
read_time: 1
title: Sin luz, agua, internet o pagos
tags: [corte, apagón, sin luz, sin agua, sin internet, sin cobertura, sin móvil, banco, tarjeta, bizum, cajero, aviso de corte]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages, Water, Financial Preparedness
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130
---

# 🔌 Sin luz, agua, internet o pagos

Responde y te llevo a los pasos de tu caso: **si ya ha pasado** o **si te han
avisado** de que va a pasar.

```decision
start: q1
nodes:
  q1: { ask: "¿El corte ya ha empezado?", yes: n1, no: s1 }
  n1: { ask: "¿Se ha ido la luz?", yes: now_power, no: n2 }
  n2: { ask: "¿Falta el agua del grifo o no es segura?", yes: now_water, no: n3 }
  n3: { ask: "¿Sin internet o sin cobertura en el móvil?", yes: now_net, no: now_pay }
  s1: { ask: "¿Te han avisado de un corte de luz?", yes: soon_power, no: s2 }
  s2: { ask: "¿De un corte de agua?", yes: soon_water, no: s3 }
  s3: { ask: "¿De una caída de internet o del móvil?", yes: soon_net, no: soon_pay }
  now_power:  { result: "Apagón: qué hacer ahora.", guide: apagon }
  now_water:  { result: "Corte de agua: qué hacer ahora.", guide: corte-de-agua }
  now_net:    { result: "Sin internet ni móvil: qué hacer ahora.", guide: sin-internet-ni-movil }
  now_pay:    { result: "Sin tarjetas, banca ni pagos con el móvil: qué hacer ahora.", guide: sin-pagos-con-tarjeta }
  soon_power: { result: "Antes de un corte de luz: prepárate.", guide: aviso-corte-de-luz }
  soon_water: { result: "Antes de un corte de agua: prepárate.", guide: aviso-corte-de-agua }
  soon_net:   { result: "Antes de una caída de internet o del móvil: prepárate.", guide: aviso-caida-de-internet }
  soon_pay:   { result: "Antes de una caída de los pagos: prepárate.", guide: aviso-caida-de-pagos }
```

## Ya ha pasado

- [Apagón](apagon.md) <!-- picto: none -->
- [Corte de agua](corte-de-agua.md) <!-- picto: none -->
- [Sin internet ni móvil](sin-internet-ni-movil.md) <!-- picto: none -->
- [Sin tarjetas, banca ni pagos con el móvil](sin-pagos-con-tarjeta.md) <!-- picto: none -->

## Te han avisado

- [Antes de un corte de luz](../preparacion/aviso-corte-de-luz.md) <!-- picto: none -->
- [Antes de un corte de agua](../preparacion/aviso-corte-de-agua.md) <!-- picto: none -->
- [Antes de una caída de internet o del móvil](../preparacion/aviso-caida-de-internet.md) <!-- picto: none -->
- [Antes de una caída de los pagos](../preparacion/aviso-caida-de-pagos.md) <!-- picto: none -->

Un corte suele arrastrar a otro: **sin luz**, en pocas horas pueden fallar <!-- picto: none -->
el agua de los edificios con bomba, las antenas del móvil, los cajeros y los
datáfonos. Mira también esas guías.
