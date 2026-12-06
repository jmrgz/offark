---
id: emergencia-apagon
category: emergencia
type: guide
priority: P0
read_time: 2
title: Power outage
tags: [blackout, power cut, outage, fridge, generator, carbon monoxide]
review: cross-checked
sources:
  - Ready.gov — Power Outages
  - CDC — What to do during a power outage
  - USFA (FEMA) — Candle fire safety
card:
  - "**Flashlights or battery lamps**, not candles"
  - "**Unplug** appliances; leave one lamp on to know when power returns"
  - "**Keep closed** the fridge (~4 h) and full freezer (~48 h)"
  - "Electric medical devices or cold medicines: **start the backup plan**"
  - "Listen to a battery or car radio"
  - "Generator and barbecue **outdoors only**: carbon monoxide is odourless and kills"
---

# 🔦 Power outage

```decision
start: q1
nodes:
  q1: { ask: "Has the power already gone out?", yes: now, no: soon }
  now:  { result: "Carry on with the steps below." }
  soon: { result: "You've been warned of a power cut: get ready beforehand.", guide: aviso-corte-de-luz }
```

## Now

1. Use **flashlights or battery lanterns**, not candles.
2. **Unplug** appliances and electronics: power can come back with a surge. <!-- picto: charge -->
   Leave one lamp on so you know when it's back.
3. **Keep** the fridge and freezer closed.
4. If someone relies on an electric **medical device** or refrigerated <!-- picto: doctor -->
   medicine, start their backup plan now.
5. Listen to the radio (battery or car) to learn how long it will last.

🧰 [Open the flashlight](tool:linterna)

## Cold food

| Appliance (kept closed) | Stays cold |
|---|---|
| Fridge | ~**4 hours** |
| Full freezer | ~**48 hours** |

Throw away food that has been **above 4 °C (40 °F) for more than 2 hours**. <!-- picto: none -->
When in doubt, throw it out.

## Heat, light and cooking safely

- Generator **outdoors only**, **6 m (20 ft)** or more from windows, doors <!-- picto: danger -->
  and garages.
- Camping stoves and grills: **outdoors only**.
- If you use candles: in a stable holder, away from anything that burns, and
  **never** leave them lit when you leave the room or go to sleep.

## ⚠️ Never

- Heat your home with a **gas oven or stove**.
- Run a generator, grill or charcoal burner **indoors**, in a garage or an
  enclosed porch: **carbon monoxide** has no smell and kills.
- Several people dizzy, with headache or nausea at once → **get into fresh
  air** and read [carbon monoxide](../fuego_energia/monoxido-de-carbono.md).
