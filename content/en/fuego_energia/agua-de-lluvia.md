---
id: fuego_energia-agua-de-lluvia
category: fuego_energia
type: guide
priority: P2
read_time: 3
title: Collect rainwater
tags: [rain, rainwater, roof, gutter, tank, first flush, diverter, chlorine]
review: cross-checked
sources:
  - "CDC — Collecting Rainwater and Your Health: An Overview (accessed 2026)"
  - Department of Health, Western Australia — Water tanks on your property (accessed 2026)
  - Texas Water Development Board — The Texas Manual on Rainwater Harvesting, 3rd ed. (2005)
  - Texas Water Development Board — Rainwater Volumes from Roof Runoff (accessed 2026)
  - NSW Health (Australia) — Rainwater and bushfires (accessed 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# 🌧️ Collect rainwater

A roof collects **a lot** of water: **1 mm of rain on 1 m² = 1 litre**. <!-- picto: none -->
But rainwater is **not safe to drink** as collected: it washes in dust, bird
droppings and roof debris. **Always disinfect it** before drinking or cooking
with it.

![Diagram: gutter, first flush and tank](../../_assets/fuego_energia/agua-lluvia-primer-lavado.svg)

## 1. Which roofs work

| ✅ OK | ❌ Don't collect from |
|---|---|
| Tile, concrete, galvanised or coated metal, polycarbonate, slate | **Treated** timber (creosote, copper salts), bitumen coatings or **lead-based paint** |
| | Areas below a wood-burner **chimney** or air-conditioner or water-heater outlets |
| | Roofs or gutters with **lead** (flashing, solder) |

Trim branches hanging over the roof and remove bird perches (wires,
antennas) if you can.

## 2. Set up the system

1. **Clean gutters** and downpipes of leaves before the rainy season.
2. Fit a **screen** or mesh at the top of the downpipe (catches leaves).
3. Install a **first-flush diverter** (see diagram): a vertical pipe, closed <!-- picto: none -->
   at the bottom, that fills with the first and dirtiest water. Once full, the
   rest flows on to the tank. **Empty it** after every rain.
4. Tank **opaque and covered** (light grows algae), with **fine mesh**
   against mosquitoes on the inlet and overflow.
5. Outlet tap **a few centimetres above the bottom**: sludge stays below. <!-- picto: none -->

No diverter? **Let the first minutes** of each rain run to waste. After <!-- picto: none -->
several dry days, let more run off.

## 3. How much you can collect

```calculator
id: lluvia-litros
inputs:
  - key: m2
    label: Roof area (m², footprint)
    default: 20
    min: 1
    hint: "Measure the ground it covers, not the slope."
  - key: mm
    label: Rainfall (mm)
    default: 10
    min: 1
    hint: "A day of moderate rain ≈ 5–20 mm."
constants:
  rendimiento: 0.8
formula: m2 * mm * rendimiento
output:
  key: litros
  label: Usable litres
  round: down
  unit: L
```

Some is lost (~20%) to splashing, evaporation and the first flush: the 80% <!-- picto: none -->
efficiency used by the Texas Water Development Board.

```calculator
id: lluvia-primer-lavado
inputs:
  - key: m2
    label: Roof area (m²)
    default: 20
    min: 1
  - key: l_m2
    label: Litres to divert per m²
    default: 0.5
    min: 0.4
    step: 0.1
    hint: "0.4–0.8 L/m². Use the high end for a dirty roof."
formula: m2 * l_m2
output:
  key: litros
  label: First flush to divert
  round: up
  unit: L
```

## 4. Before drinking it

1. If it's cloudy, let it **settle** and filter it through a cloth.
2. **Boil** for 1 minute or use **bleach suitable** for drinking water: see
   [Make water safe to drink](../agua/potabilizar.md).
3. For the whole tank, with **12.5%** liquid chlorine (pool chlorine,
   unstabilised): **40 ml per 1,000 L** of water actually in the tank. Mix and
   wait **at least 2 hours**.
4. Undisinfected, use it only for **washing, flushing the toilet or <!-- picto: none -->
   watering** plants that aren't eaten raw.

## 5. Upkeep

| Every… | Do |
|---|---|
| Rain | Empty the first-flush diverter |
| Month | Check mesh and lid; no mosquito larvae |
| Season | Clean gutters and screens |
| 2–3 years | Remove sludge from the bottom |

## ⚠️ Don't

- Drink rainwater **without boiling or disinfecting** it.
- Collect after a nearby **fire** left ash on the roof: disconnect the
  downpipe and let the **first rain** (or a roof wash) run to waste. If ash
  already got in, empty and clean the tank.
- Collect from roofs with **broken or sanded** asbestos.
- Use **stabilised** pool chlorine (with cyanurate) or pool tablets.
- **Climb inside** the tank to clean it: there isn't enough air.
- Connect the tank to mains water pipes.

More: [Store water](../agua/almacenar-agua.md) ·
[How much water to store](../agua/cuanta-guardar.md) ·
[Homemade water filter](../agua/filtro-casero.md).

➕ More in Packs: *Appropedia*.
