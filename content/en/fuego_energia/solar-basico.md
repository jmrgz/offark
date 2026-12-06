---
id: fuego_energia-solar-basico
category: fuego_energia
type: calculator
priority: P2
read_time: 4
title: Small 12 V solar setup
tags: [solar, panel, battery, 12 V, charge controller, Wh, Ah, calculator, autonomy]
review: sourced
sources:
  - Penn State, AE 868 Commercial Solar Electric Systems — Stand-alone system sizing (accessed 2026)
  - "NREL — PVWatts Version 5 Manual (2014): default system losses 14%"
  - Morningstar Corp. — Basic System Sizing Design Concepts (2022)
  - European Commission, JRC — PVGIS 5.2, monthly irradiation 2015–2020 (accessed 2026)
  - Victron Energy — Wiring Unlimited and 12.8 V Smart LiFePO4 battery datasheets (accessed 2026)
  - Renogy — Connecting the battery before solar panels (accessed 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# ☀️ Small 12 V solar setup

One panel, a **charge controller**, a battery and 12 V devices (LED lights, <!-- picto: solar_panel -->
radio, USB charger). Enough for some light and to charge phones off the grid.

![Diagram: panel, controller, battery and loads](../../_assets/fuego_energia/solar-12v.svg)

## 1. Work out your daily use (Wh)

**Watts × hours of use = Wh.** The watts are on the label. <!-- picto: none -->

| Device | Example | Wh/day |
|---|---|---|
| One phone charge | 4,000 mAh battery (≈ 15 Wh) | **~15–20** |
| 5 W 12 V LED bulb | 4 hours | **20** |
| 2 W radio | 3 hours | **6** |
| 50 W laptop | 2 hours | **100** |

Add it all up. Example: 2 phones + 2 lights for 4 h + radio ≈ **90 Wh/day**. <!-- picto: none -->

## 2. Calculator: panel

```calculator
id: solar-panel-w
inputs:
  - key: wh
    label: Use (Wh per day)
    default: 90
    min: 1
  - key: hsp
    label: Peak sun hours
    default: 2.5
    min: 0.5
    step: 0.5
    hint: "For the worst month, not daylight hours. Winter: very few."
constants:
  rendimiento: 0.7
formula: wh / (hsp * rendimiento)
output:
  key: w
  label: Panel needed
  round: up
  unit: W
```

**Peak sun hours** = equivalent hours of full sun. A winter day with 9 h of <!-- picto: none -->
daylight may give only **1–3**. Size for the **worst month** you'll use it.

| Place (panel tilted at latitude) | December | June |
|---|---|---|
| Seville | ~4.5 | ~7 |
| Madrid | ~4 | ~7 |
| A Coruña | ~2.7 | ~5 |
| Berlin | ~1.4 | ~5 |

These are **averages**: cloudy weeks are much worse. That's why the
calculator starts at 2.5.

The **0.7** in the formula combines system losses (~14%) and what's lost <!-- picto: none -->
charging and discharging the battery (~20% for lead-acid).

## 3. Calculator: battery

```calculator
id: solar-bateria-ah
inputs:
  - key: wh
    label: Use (Wh per day)
    default: 90
    min: 1
  - key: dias
    label: Sunless days it must last
    default: 3
    min: 1
    hint: "3–5 days is typical."
  - key: dod
    label: Maximum discharge (%)
    default: 50
    min: 20
    max: 90
    step: 10
    hint: "Lead-acid or AGM: 50. Lithium LiFePO4: 80."
constants:
  voltios: 12
formula: wh * dias / (voltios * dod / 100)
output:
  key: ah
  label: 12 V battery
  round: up
  unit: Ah
```

| Use | Panel (2.5 sun h) | Lead battery, 3 days |
|---|---|---|
| 50 Wh | ~29 W | ~25 Ah |
| 90 Wh | ~52 W | ~45 Ah |
| 200 Wh | ~115 W | ~100 Ah |

The maximum discharge (50% lead-acid, 80% lithium) is what manufacturers <!-- picto: none -->
recommend: shallower discharge makes the battery last longer.

## 4. Setting up

1. Panel **facing south** (northern hemisphere; north in the southern), <!-- picto: solar_panel -->
   tilted roughly **at your latitude**, with **no shade at all**.
2. **Always** a **charge controller** between panel and battery. Connect the
   **battery first** to the controller, then the panel.
3. A **fuse** on the positive cable, **as close as possible** to the battery.
4. **Short, thick** cables: at 12 V, thin wire heats up and wastes a lot of
   energy.
5. Lead-acid battery: in a **ventilated** place (it releases hydrogen while <!-- picto: none -->
   charging) and **outside living space** if you can.

To take it apart, the other way round: **panel first**, then battery. If your
controller's manual says otherwise, follow the manual.

## ⚠️ Don't

- Connect the panel **straight** to the battery without a controller.
- **Short-circuit** the terminals: a car battery can melt a spanner and burn
  you.
- Fully drain a lead-acid battery: it's ruined within a few cycles.
- Charge lithium batteries **below 0 °C** (some, below 5 °C: check the
  datasheet) or if they're swollen.
- Smoke or make sparks near lead-acid batteries while charging.

More: [Batteries and solar](baterias-y-solar.md) ·
[Charge your phone without the grid](cargar-movil-sin-red.md) ·
[Save phone battery](ahorrar-bateria.md).

➕ More in Packs: *Appropedia*.
