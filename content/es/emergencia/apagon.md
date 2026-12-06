---
id: emergencia-apagon
category: emergencia
type: guide
priority: P0
read_time: 2
title: Apagón
tags: [apagón, luz, corte eléctrico, nevera, generador, monóxido]
review: cross-checked
sources:
  - Ready.gov — Power Outages
  - CDC — What to do during a power outage
  - USFA (FEMA) — Candle fire safety
card:
  - "**Linternas o lámparas de pilas**, no velas"
  - "**Desenchufa** aparatos; deja una lámpara encendida para saber cuándo vuelve"
  - "**No abras** nevera (~4 h) ni congelador lleno (~48 h)"
  - "Aparatos médicos o medicinas en frío: **activa su plan alternativo**"
  - "Escucha la radio de pilas o del coche"
  - "Generador y barbacoa **solo fuera**: el monóxido no huele y mata"
---

# 🔦 Apagón

```decision
start: q1
nodes:
  q1: { ask: "¿Ya se ha ido la luz?", yes: now, no: soon }
  now:  { result: "Sigue con los pasos de abajo." }
  soon: { result: "Te han avisado de un corte: prepárate antes.", guide: aviso-corte-de-luz }
```

## Ya

1. Usa **linternas o lámparas de pilas**, no velas.
2. **Desenchufa** aparatos y electrónica: la luz puede volver con un pico. <!-- picto: charge -->
   Deja una lámpara encendida para saber cuándo vuelve.
3. **No abras** la nevera ni el congelador.
4. Si alguien depende de un **aparato médico** eléctrico o de medicinas en <!-- picto: doctor -->
   frío, activa ya su plan alternativo.
5. Escucha la radio (de pilas o del coche) para saber cuánto durará.

🧰 [Abrir la linterna](tool:linterna)

## Comida en frío

| Aparato (cerrado) | Aguanta frío |
|---|---|
| Nevera | ~**4 horas** |
| Congelador lleno | ~**48 horas** |

Tira la comida que haya estado **a más de 4 °C durante más de 2 horas**. <!-- picto: none -->
En la duda, tírala.

## Calor, luz y cocina sin riesgo

- Generador **solo al aire libre**, a **6 m** o más de ventanas, puertas y <!-- picto: danger -->
  garajes.
- Hornillos de camping y barbacoas: **solo fuera**.
- Si usas velas: en soporte estable, lejos de lo que arde, y **nunca** las
  dejes encendidas al salir de la habitación o al dormir.

## ⚠️ Nunca

- Calentar la casa con el **horno o los fuegos de gas**.
- Generador, barbacoa o brasero **dentro** de casa, garaje o terraza cerrada:
  el **monóxido de carbono** no huele y mata.
- Mareo, dolor de cabeza o náuseas en varias personas a la vez → **sal al
  aire libre** y lee [monóxido de carbono](../fuego_energia/monoxido-de-carbono.md).
