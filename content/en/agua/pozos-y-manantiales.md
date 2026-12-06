---
id: agua-pozos-y-manantiales
category: agua
type: guide
priority: P1
read_time: 4
title: "Wells and springs: protect and disinfect"
tags: [water, well, spring, source, well disinfection, flood, chlorination, calculator]
review: cross-checked
sources:
  - CDC — How to Disinfect Wells After an Emergency (accessed 2026)
  - "WHO — Guidelines for drinking-water quality, 4th ed. with addenda (2022): sanitary inspection of wells and springs"
  - "Sphere Project — Sphere Handbook (2018), Water supply and Sanitation: distances to latrines"
  - EPA — What to Do After the Flood, private wells (accessed 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Latrines, rubbish and animals **30 m or more** away, and **downhill**"
  - "Well: **raised wall, cover** and ground that drains water away"
  - "A bucket and rope **for the well only**, never touching the ground"
  - "Even if it looks clean: **treat** drinking water"
  - "After a flood: **chlorinate the well** (1 L of 5 % bleach per 500 L) and wait 12 h"
  - "**Never** climb down a well: gases and collapses kill"
---

# 💧 Wells and springs: protect and disinfect

A well or spring can supply water for **months**. What fouls them most is <!-- picto: water -->
faeces (human and animal) washed in by rain. Protect them
and **always treat drinking water**: [Make water safe to drink](potabilizar.md).

## 1. Protect the source

| What | How |
|---|---|
| **Distance** | Latrines, pits, rubbish, manure and animal pens **30 m or more** away, and always **lower** than the source |
| **Animals** | Fence off a few metres around it with wire or branches; give them a separate trough |
| **Well wall** | At least **50 cm** above the ground, with a **cover** that closes |
| **Ground around it** | A slab, stones or packed clay sloping **away from it**, and a ditch to carry spilled water off |
| **Bucket and rope** | For the well only; hang them up so they **never touch the ground**. Better still, a hand pump |
| **Spring** | Collect the water **where it emerges**, with a clean pipe or channel. No latrines or livestock on the slope **above** |

## 2. Daily use

1. Wash your hands before drawing water. <!-- picto: wash -->
2. Carry it in clean containers with lids. <!-- picto: none -->
3. **Don't wash clothes, yourself or animals** next to the source: do it <!-- picto: none -->
   30 m or more away, with water you've already drawn.
4. Check the water every day: if its **colour, smell or taste** changes, treat it as suspect. <!-- picto: water -->

## 3. Be suspicious if…

- The well or spring has been **flooded** or runoff has got into it. <!-- picto: flood -->
- There are **dead animals**, faeces or rubbish near it or in it. <!-- picto: none -->
- Several people drinking from it have **diarrhoea**. <!-- picto: diarrhoea -->

Then: don't drink it without boiling or chlorinating, and disinfect the well (step 4). <!-- picto: none -->

## 4. Disinfect a well (after a flood or contamination)

```calculator
id: pozo-lejia-litros
inputs:
  - key: d
    label: Well diameter (m)
    default: 1
    min: 0.05
    step: 0.05
  - key: h
    label: Depth of water in the well (m)
    default: 3
    min: 0.1
    step: 0.1
    hint: "From the water surface to the bottom."
formula: d * d * h * 1.57
output:
  key: litros
  label: "Unscented 5–6 % bleach"
  unit: L
  decimals: 1
```

That's **1 L of bleach for every 500 L of water** in the well. <!-- picto: none -->

1. **Switch off the power** to the pump, if there is one. <!-- picto: none -->
2. Pump or bucket water out until it runs **clear**. <!-- picto: none -->
3. Mix the bleach in a bucket with **10–20 L of water** and pour it into the well, <!-- picto: none -->
   away from cables.
4. **Mix it**: pour water back into the well by the bucketful (or with a hose from a tap) <!-- picto: none -->
   and wet the well **walls** thoroughly for 5–10 minutes.
5. If the well supplies the house, open each tap until it **smells of chlorine**, then close it. <!-- picto: none -->
6. Wait **at least 12 hours** without using the water. <!-- picto: time -->
7. Run the chlorinated water out onto **bare ground**, away from rivers, <!-- picto: none -->
   ponds and the septic tank, until it **no longer smells** of chlorine.
8. Keep **boiling or chlorinating** drinking water. If there's a lab, have it <!-- picto: water -->
   tested after **7–10 days**.

## ⚠️ No

- **Never climb down** a well or into a closed pump house: there may be <!-- picto: danger -->
  odourless gases that knock you out in seconds, and the walls can collapse.
- Don't trust that the well water "has always been fine": after a <!-- picto: none -->
  flood, it isn't.
- If the water may contain **petrol, diesel or chemicals** (smell, sheen), neither <!-- picto: none -->
  boiling nor chlorinating fixes it: don't drink it.
- Don't dig latrines or bury rubbish or animals uphill from the source.

More: [Find water](encontrar-agua.md) · [Pit and trench latrines](../higiene/letrina-de-pozo.md).

➕ More in Packs: *Appropedia*.
