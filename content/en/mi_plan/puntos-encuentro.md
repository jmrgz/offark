---
id: mi_plan-puntos-encuentro
category: mi_plan
type: template
priority: P0
read_time: 4
title: Meeting points
tags: [meeting point, reunite, evacuation, family, map, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (accessed 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (accessed 2026)
---

# 📍 Meeting points

If you get separated and there's no signal, **everyone will know where to <!-- picto: none -->
go**. They are stored **encrypted on this phone**. To save the exact spot, type
its **coordinates** in *Location* (copy them from the GPS): it then shows on
OffArk's map too.

| Point | When | How to choose it |
|---|---|---|
| **Next to home** | Fire or building evacuation | A few metres away, easy to see, clear of smoke |
| **Outside the neighbourhood** | You can't get home | A place everyone knows, reachable on foot |
| **Out of town** | Area evacuation | Family or friends' home, away from the main hazard |

- Avoid **flood-prone areas**, riverbeds, basements and the foot of **tall
  buildings** or façades that could fall.
- Agree **how long to wait** and what to do if someone doesn't arrive (leave
  a note, tell the out-of-area contact).
- **Walk there at least once** with the children so they know the way.
  You can [record the route on the map](../usar_offark/mapas-sin-conexion.md).

🧰 [Show my coordinates (GPS)](tool:gps) · [Open the map](tool:mapa) <!-- picto: map -->

```form
sections:
  - title: "Meeting points"
    repeat: true
    fields:
      - { key: name, label: "Name of the point", type: text, hint: "Next to home, outside the neighbourhood, out of town…" }
      - { key: when, label: "When to use it", type: text }
      - { key: place, label: "Description of the place", type: textarea, hint: "What you can see, exactly where to wait" }
      - { key: location, label: "Location", type: location }
      - { key: route, label: "How to get there (on foot)", type: textarea }
      - { key: wait_time, label: "How long to wait", type: text }
      - { key: if_missing, label: "If someone doesn't arrive", type: textarea, hint: "Where to leave a note, whom to tell" }
      - { key: practiced, label: "We've walked it together", type: checkbox }
```

## ⚠️ Don't

- Don't pick a place only one person in the house knows.
- Don't go back into a burning or damaged building to look for someone: alert the
  fire or emergency services if available.
