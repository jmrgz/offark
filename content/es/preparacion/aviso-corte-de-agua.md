---
id: preparacion-aviso-corte-de-agua
category: preparacion
type: checklist
priority: P0
read_time: 2
title: Antes de un corte de agua
tags: [aviso de corte, corte programado, agua, grifo, llenar, preparar, calentador]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - CDC — Creating and Storing an Emergency Water Supply
card:
  - "**Llena** botellas y ollas para beber y cocinar"
  - "Bañera o cubos para el **váter** y la limpieza"
  - "Lava ropa y platos **antes** del corte"
  - "Calentador eléctrico: **apágalo** si se va a vaciar"
  - "Al volver, deja **correr el agua** hasta que salga clara"
---

# 🚰 Antes de un corte de agua

```decision
start: q1
nodes:
  q1: { ask: "¿Ya se ha cortado el agua?", yes: now, no: soon }
  now:  { result: "Ve a lo urgente: qué hacer en un corte de agua.", guide: corte-de-agua }
  soon: { result: "Sigue con la lista de abajo y marca lo que hagas." }
```

Te han avisado de un corte de agua. Marca lo que vayas haciendo: se guarda <!-- picto: none -->
en el móvil.

## ¿Es un aviso de verdad?

- Compruébalo en la **web o el teléfono oficial** de tu compañía de agua o <!-- picto: none -->
  del ayuntamiento, no en el enlace o el número del mensaje.

## Agua para beber y cocinar

- [ ] Llena botellas y ollas limpias con tapa: unos **4 litros por persona y día** que dure el corte
- [ ] Compra agua embotellada si el corte va a ser largo
- [ ] Agua para mascotas

Cuánta hace falta: [cuánta agua guardar](../agua/cuanta-guardar.md).

## Agua para todo lo demás

- [ ] Llena la **bañera** o cubos: para la cisterna del váter y para limpiar
- [ ] Lava la ropa, los platos y dúchate **antes** del corte
- [ ] Ten **gel con alcohol** y toallitas para las manos

## Casa

- [ ] Calentador o termo **eléctrico**: apágalo si se puede quedar sin agua
- [ ] Sabe dónde está la **llave de paso** general de tu casa

## Cuando vuelva el agua

1. Abre un grifo y deja **correr el agua** unos minutos, hasta que salga <!-- picto: none -->
   clara y sin aire.
2. Si dicen que **no es segura**, no la bebas sin tratarla: [potabilizar agua](../agua/potabilizar.md).
3. Vuelve a encender el calentador cuando tenga agua.

Si el corte ya ha empezado: [qué hacer en un corte de agua](../emergencia/corte-de-agua.md).
