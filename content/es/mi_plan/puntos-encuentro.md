---
id: mi_plan-puntos-encuentro
category: mi_plan
type: template
priority: P0
read_time: 4
title: Puntos de encuentro
tags: [punto de encuentro, reunirse, evacuación, familia, mapa, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consultado 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (consultado 2026)
---

# 📍 Puntos de encuentro

Si os separáis y no hay cobertura, **todos sabrán adónde ir**. Se guardan <!-- picto: none -->
**cifrados en este móvil**. Para guardar el punto exacto, escribe sus
**coordenadas** en *Ubicación* (cópialas del GPS): así sale también en el
mapa de OffArk.

| Punto | Para cuándo | Cómo elegirlo |
|---|---|---|
| **Junto a casa** | Incendio o evacuar el edificio | A pocos metros, fácil de ver, fuera del alcance del humo |
| **Fuera del barrio** | No se puede volver a casa | Sitio conocido por todos y accesible a pie |
| **Fuera de la ciudad** | Evacuación de la zona | Casa de familia o amigos, en otra dirección del riesgo principal |

- Evita **zonas inundables**, cauces, sótanos y la base de **edificios altos**
  o fachadas que puedan caer.
- Acordad **cuánto esperar** y qué hacer si alguien no llega (dejar nota,
  avisar al contacto fuera de la zona).
- **Id andando al menos una vez** con los niños para que conozcan el camino.
  Puedes [grabar la ruta en el mapa](../usar_offark/mapas-sin-conexion.md).

🧰 [Ver mis coordenadas (GPS)](tool:gps) · [Abrir el mapa](tool:mapa) <!-- picto: map -->

```form
sections:
  - title: "Puntos de encuentro"
    repeat: true
    fields:
      - { key: name, label: "Nombre del punto", type: text, hint: "Junto a casa, fuera del barrio, fuera de la ciudad…" }
      - { key: when, label: "Cuándo usarlo", type: text }
      - { key: place, label: "Descripción del lugar", type: textarea, hint: "Qué se ve, dónde esperar exactamente" }
      - { key: location, label: "Ubicación", type: location }
      - { key: route, label: "Cómo llegar (a pie)", type: textarea }
      - { key: wait_time, label: "Cuánto esperar", type: text }
      - { key: if_missing, label: "Si alguien no llega", type: textarea, hint: "Dónde dejar una nota, a quién avisar" }
      - { key: practiced, label: "Lo hemos recorrido juntos", type: checkbox }
```

## ⚠️ No hagas

- No elijas un sitio que solo conozca una persona de la casa.
- No vuelvas a un edificio en llamas o dañado para buscar a alguien: avisa a
  los bomberos o servicios de emergencia si están disponibles.
