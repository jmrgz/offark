---
id: evacuacion-me-voy-o-me-quedo
category: evacuacion
type: decision
priority: P0
read_time: 1
title: Should I go or stay?
tags: [evacuate, shelter in place, stay, decide, shelter]
review: sourced
sources:
  - Ready.gov (FEMA) — Evacuation (2026)
  - Ready.gov (FEMA) — Shelter (2026)
  - Ready.gov (FEMA) — Radiation Emergencies (2026)
card:
  - "**Official orders come first**: evacuate or shelter in place"
  - "Fire, rising water or damage and a safe way out → **leave now**"
  - "Leaving means crossing fire, smoke or water → **stay**, go up and signal"
  - "Water, food, light and medicines for 3 days → **stay** and keep informed"
  - "Chemical or radioactive cloud: usually **stay inside**"
  - "If you go, **go early** and leave a note"
---

# 🤔 Should I go or stay?

**Official orders come first.** If there are none, answer:

```decision
start: q1
nodes:
  q1: { ask: "Have the authorities ordered an evacuation?", yes: go, no: q2 }
  q2: { ask: "Have they told you to shelter in place (stay inside)?", yes: shelter, no: q3 }
  q3: { ask: "Is there fire, rising water or damage to your home?", yes: q4, no: q5 }
  q4: { ask: "Can you get out without crossing fire, smoke or moving water?", yes: go, no: trapped }
  q5: { ask: "Do you have water, food, light and medicines for 3 days?", yes: stay, no: q6 }
  q6: { ask: "Can you safely get to someone's home or a shelter?", yes: refuge, no: stay }
  go:      { result: "Leave now. Grab your go bag and tell your contact.", guide: evacuar-en-coche }
  shelter: { result: "Get inside, close up and seal. Listen to the radio.", guide: nube-toxica }
  trapped: { result: "Don't go out. Get to the highest point and signal for help.", guide: sos-y-senales }
  stay:    { result: "Stay home and keep informed.", guide: kit-72h-casa }
  refuge:  { result: "Go to an official shelter or to someone you trust.", guide: refugios-oficiales }
```

## Remember

- **Leave early**: before the weather or traffic traps you.
- If you leave: [by car](evacuar-en-coche.md) or [on foot](evacuar-a-pie.md). <!-- picto: none -->
  Leave a note saying **when** you left and **where** you're going.
- Chemical or radioactive cloud: you usually **stay inside** →
  [toxic cloud](../emergencia/nube-toxica.md),
  [nuclear accident](../emergencia/accidente-nuclear.md).
