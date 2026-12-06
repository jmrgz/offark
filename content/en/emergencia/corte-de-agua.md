---
id: emergencia-corte-de-agua
category: emergencia
type: guide
priority: P0
read_time: 2
title: Water outage
tags: [water, outage, no water, supply, boil water notice, drought]
review: cross-checked
sources:
  - CDC — Make Water Safe During an Emergency (2026)
  - CDC — How to Find Clean Water in an Emergency (2026)
  - "WHO — Hand Hygiene: Why, How & When (2009)"
  - "American Red Cross — Flood Safety: fill bathtub and sinks; that water only for the toilet and cleaning (accessed 2026)"
  - "Government of Alberta — Water shortages: bucket of non-potable water to flush (accessed 2026)"
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**Fill** bottles, pots and the bathtub as soon as it's announced"
  - "If tap water **isn't safe**: no drinking, cooking, teeth, ice or baby bottles"
  - "Share out: **drinking first**, then cooking, then hygiene"
  - "Hidden water: **water heater**, toilet tank (not bowl), ice, canned food liquid"
  - "If in doubt, **purify it**"
  - "**Never**: radiators, pool water or water with fuel or chemicals"
---

# 🚱 Water outage

```decision
start: q1
nodes:
  q1: { ask: "Has the water already been cut off?", yes: now, no: soon }
  now:  { result: "Carry on with the steps below." }
  soon: { result: "You've been warned of an outage: get ready beforehand.", guide: aviso-corte-de-agua }
```

## Now

1. **Fill** bottles, pots and the bathtub **as soon as** an outage is <!-- picto: water -->
   announced (bathtub water: for cleaning and the toilet only).
2. If you're told tap water **isn't safe**: don't use it for drinking, <!-- picto: danger -->
   cooking, brushing teeth, dishes, hands, ice or baby formula.
3. Ration: **drinking first**, then cooking, then hygiene. <!-- picto: water -->
   How much you need: [how much water to store](../agua/cuanta-guardar.md).

## Hidden water at home

| Usable | Condition |
|---|---|
| **Water heater** tank | Not the central-heating circuit |
| Toilet **cistern/tank** (not the bowl) | Clear, no cleaning tablets |
| **Ice cubes** | Made with safe water |
| Liquid from canned **fruit and vegetables** | — |

If in doubt, **treat it**: [make water safe](../agua/potabilizar.md).

## Saving water

- Wash hands with a little water and soap, or alcohol gel if they're not
  visibly dirty.
- Toilet: flush with a bucket of used water, not every time. <!-- picto: toilet -->

## ⚠️ Don't

- Drink water from **radiators or boilers** of the heating system.
- Drink **pool or hot-tub** water (cleaning only).
- Use water with **fuel or chemicals**: neither boiling nor bleach fixes it.

➕ More in Packs: *Appropedia*.
