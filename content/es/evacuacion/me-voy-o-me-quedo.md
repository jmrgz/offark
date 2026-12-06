---
id: evacuacion-me-voy-o-me-quedo
category: evacuacion
type: decision
priority: P0
read_time: 1
title: ¿Me voy o me quedo?
tags: [evacuar, confinarse, quedarse, decidir, refugio]
review: sourced
sources:
  - Ready.gov (FEMA) — Evacuation (2026)
  - Ready.gov (FEMA) — Shelter (2026)
  - Ready.gov (FEMA) — Radiation Emergencies (2026)
card:
  - "**Las órdenes oficiales mandan**: evacuar o confinarse"
  - "Fuego, agua subiendo o daños y puedes salir seguro → **vete ya**"
  - "Si salir obliga a cruzar fuego, humo o agua → **quédate**, sube y haz señales"
  - "Agua, comida, luz y medicinas para 3 días → **quédate** informado"
  - "Nube química o radiactiva: lo normal es **quedarse dentro**"
  - "Si te vas, **vete pronto** y deja una nota"
---

# 🤔 ¿Me voy o me quedo?

**Las órdenes oficiales mandan.** Si no hay ninguna, responde:

```decision
start: q1
nodes:
  q1: { ask: "¿Las autoridades han ordenado evacuar?", yes: go, no: q2 }
  q2: { ask: "¿Han pedido confinarse (quedarse dentro)?", yes: shelter, no: q3 }
  q3: { ask: "¿Hay fuego, agua subiendo o daños en tu casa?", yes: q4, no: q5 }
  q4: { ask: "¿Puedes salir sin cruzar fuego, humo ni agua que corre?", yes: go, no: trapped }
  q5: { ask: "¿Tienes agua, comida, luz y medicinas para 3 días?", yes: stay, no: q6 }
  q6: { ask: "¿Puedes ir seguro a casa de alguien o a un refugio?", yes: refuge, no: stay }
  go:      { result: "Vete ya. Coge la mochila y avisa a tu contacto.", guide: evacuar-en-coche }
  shelter: { result: "Entra, cierra y sella. Escucha la radio.", guide: nube-toxica }
  trapped: { result: "No salgas. Sube a lo más alto y haz señales para pedir ayuda.", guide: sos-y-senales }
  stay:    { result: "Quédate en casa y sigue informado.", guide: kit-72h-casa }
  refuge:  { result: "Ve a un refugio oficial o a casa de alguien de confianza.", guide: refugios-oficiales }
```

## Recuerda

- **Vete pronto**: antes de que el tiempo o el tráfico te atrapen.
- Si te vas: [en coche](evacuar-en-coche.md) o [a pie](evacuar-a-pie.md). <!-- picto: none -->
  Deja una nota diciendo **cuándo** te fuiste y **a dónde**.
- Nube química o radiactiva: lo normal es **quedarse dentro** →
  [nube tóxica](../emergencia/nube-toxica.md),
  [accidente nuclear](../emergencia/accidente-nuclear.md).
