---
id: fuego_energia-cables-y-fusibles-12v
category: fuego_energia
type: guide
priority: P2
read_time: 4
title: "12 V electricity: cables, fuses and connections"
tags: [12 V, cable, cross-section, fuse, battery, inverter, connections, voltage, multimeter, calculator]
review: cross-checked
sources:
  - Victron Energy — Wiring Unlimited (accessed 2026)
  - "Blue Sea Systems — Circuit protection: fuse within 18 cm of the battery, per ABYC E-11 (accessed 2026)"
  - "Battery University — BU-903: How to Measure State-of-charge (accessed 2026)"
  - Renogy — Connecting the battery before solar panels (accessed 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Amps = **watts ÷ 12**"
  - "At 12 V thin cable **heats up and wastes power**: short and thick"
  - "**Fuse** on the positive, **within 20 cm** of the battery"
  - "Red **+**, black **−**; crimped terminals, not tape"
  - "Connect **+ first**, − last; disconnect the other way round"
  - "230 V inverter: **kills just like a wall socket**"
---

# 🔋 12 V electricity: cables, fuses and connections

With a 12 V battery (car, motorbike or solar) you can have light, radio and <!-- picto: battery -->
phone charging for months. 12 V won't give you a dangerous shock, but a
**short circuit** melts metal and **starts fires**. Solar setup:
[Small 12 V solar setup](solar-basico.md).

## 1. How much current

**Amps = watts ÷ 12.** <!-- picto: none -->

| Device | Watts | Amps at 12 V |
|---|---|---|
| LED light | 5 | ~0.4 |
| Radio | 10 | ~0.8 |
| Dual USB charger | 25 | ~2 |
| 12 V fridge | 50 | ~4 |
| Inverter running a laptop | 100 | ~9 |

## 2. Which cable

```calculator
id: cable-12v-mm2
inputs:
  - key: metros
    label: Distance from battery to device (m, one way)
    default: 3
    min: 0.1
    step: 0.5
  - key: amperios
    label: Current (A)
    default: 5
    min: 0.1
    step: 0.5
    hint: "Watts ÷ 12."
formula: metros * amperios / 10
output:
  key: mm2
  label: Minimum cable cross-section (to lose ≤ 3 %)
  unit: mm²
  decimals: 1
```

Choose the standard cable size **equal to or larger** than the result that can also carry the current: <!-- picto: none -->

| Cross-section | Maximum current (safe) | Typical fuse |
|---|---|---|
| 1.5 mm² | 10 A | 7.5–10 A |
| 2.5 mm² | 16 A | 15 A |
| 4 mm² | 20 A | 20 A |
| 6 mm² | 30 A | 25–30 A |
| 10 mm² | 40 A | 40 A |
| 16 mm² | 60 A | 60 A |
| 25 mm² | 80 A | 80 A |
| 35 mm² | 100 A | 100 A |

## 3. Fuses

1. A **fuse on the positive cable**, **within 20 cm** of the battery. <!-- picto: battery -->
2. Choose one **slightly higher** than the normal current (×1.25) and **lower** than
   what the cable can carry (table above). <!-- picto: none -->
3. Each branch with thinner cable gets **its own** smaller **fuse**. <!-- picto: none -->
4. If a fuse blows, **find the cause** before replacing it, and fit one of the
   **same rating**. <!-- picto: none -->

## 4. Connections

1. **Red = positive (+), black = negative (−).** Mark the cables if they aren't coloured. <!-- picto: none -->
2. Joins with **crimped terminals** or a terminal block, and heat-shrink tubing or insulating
   tape over them. <!-- picto: tools -->
3. At the battery, **ring terminals** tightened well. A loose terminal <!-- picto: battery -->
   heats up.
4. Connect the **positive first** and the **negative last**. To disconnect, <!-- picto: none -->
   **negative first**.
5. Fit a **main switch** or isolator near the battery if you can. <!-- picto: battery -->
6. Secure the cables so they don't rub against metal edges. <!-- picto: none -->

## 5. How much charge is left? (lead-acid battery)

Measure with a multimeter **at rest** (2–3 hours without charging or drawing power): <!-- picto: battery -->

| Volts | Approximate charge |
|---|---|
| 12.7 | 100 % |
| 12.4 | 75 % |
| 12.2 | 50 % — **recharge now** |
| 12.0 | 25 % |
| 11.9 or less | Flat: it's getting damaged |

## 6. Car battery and inverters

- With the car: use the cigarette-lighter socket (usually rated **10–15 A**, about <!-- picto: car -->
  120–180 W) or run the engine for a while outdoors. Don't let the battery get so
  low that the car won't start.
- **Inverter** (12 V → 230 V): its output **kills just like a household socket**. <!-- picto: danger -->
  Put it **close to the battery** with thick cable and a fuse: a
  1,000 W inverter draws **about 90 A**.
- To charge phones and run lights, direct **12 V or USB devices** are better: you <!-- picto: phone -->
  lose less than with an inverter.

## ⚠️ No

- Don't **bridge the terminals** with tools, rings or watches: <!-- picto: none -->
  take off metal items before working.
- Don't fit a **bigger** fuse, or a nail or foil in its place. <!-- picto: none -->
- Don't join cables by twisting them and taping them for high currents. <!-- picto: none -->
- Don't use thin lamp flex for the battery or the inverter. <!-- picto: none -->
- Don't charge lead-acid batteries in closed rooms or near flames or sparks. <!-- picto: none -->

More: [Batteries and solar](baterias-y-solar.md) · [Charge your phone without the grid](cargar-movil-sin-red.md).

➕ More in Packs: *Appropedia*.
