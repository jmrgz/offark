---
id: preparacion-aviso-corte-de-agua
category: preparacion
type: checklist
priority: P0
read_time: 2
title: Before a water outage
tags: [outage notice, planned outage, water, tap, fill up, get ready, water heater]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - CDC — Creating and Storing an Emergency Water Supply
card:
  - "**Fill** bottles and pots for drinking and cooking"
  - "Bathtub or buckets for the **toilet** and cleaning"
  - "Do the laundry and dishes **before** the outage"
  - "Electric water heater: **turn it off** if it's going to run dry"
  - "When it's back, let **the water run** until it's clear"
---

# 🚰 Before a water outage

```decision
start: q1
nodes:
  q1: { ask: "Has the water already been cut off?", yes: now, no: soon }
  now:  { result: "Go to what's urgent: what to do in a water outage.", guide: corte-de-agua }
  soon: { result: "Carry on with the list below and tick what you do." }
```

You've been warned of a water outage. Tick things off as you go: it's saved <!-- picto: none -->
on your phone.

## Is the notice real?

- Check it on the **official website or phone number** of your water company or <!-- picto: none -->
  the town hall, not the link or number in the message.

## Water for drinking and cooking

- [ ] Fill clean bottles and saucepans with lids: about **4 litres per person per day** of the outage
- [ ] Buy bottled water if the outage will be long
- [ ] Water for pets

How much you need: [how much water to store](../agua/cuanta-guardar.md).

## Water for everything else

- [ ] Fill the **bathtub** or buckets: for flushing the toilet and for cleaning
- [ ] Wash your clothes and the dishes and have a shower **before** the outage
- [ ] Have **alcohol hand gel** and wipes for your hands

## Home

- [ ] **Electric** boiler or immersion heater: turn it off if it may run dry
- [ ] Know where the main **stopcock** of your home is

## When the water comes back

1. Open a tap and let **the water run** for a few minutes, until it comes out <!-- picto: none -->
   clear and without air.
2. If they say it's **not safe**, don't drink it without treating it: [make water safe to drink](../agua/potabilizar.md).
3. Turn the water heater back on once it has water.

If the outage has already started: [what to do in a water outage](../emergencia/corte-de-agua.md).
