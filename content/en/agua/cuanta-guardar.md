---
id: agua-cuanta-guardar
category: agua
type: calculator
priority: P0
read_time: 2
title: How much water to store
tags: [water, storage, stockpile, calculator, 72 hours]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - FEMA / Ready.gov — Build a Kit
  - European Commission — Preparedness Union Strategy, JOIN(2025) 130 (minimum 72 h self-sufficiency)
  - "Sphere Project — Sphere Handbook (2018), water supply standard: survival 2.5–3 L/day; minimum 15 L/day with hygiene and cooking"
  - "WHO/WEDC — Technical Note for Emergencies No. 9 (2013): how much water is needed"
  - "Switzerland, Federal Office for National Economic Supply (FONES) — emergency stock: 9 L per person (3 L/day for drinking and cooking)"
  - AAHA — Fluid Therapy Guidelines for Dogs and Cats (2024) and Merck Veterinary Manual — Maintenance Fluid Plan (pet water)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**4 litres per person per day** (drinking and some hygiene)"
  - "**At least 3 days**; more if you have room"
  - "Example: 4 people × 3 days = **48 L**"
  - "More in heat (**need can double**), children, breastfeeding or sick people"
  - "Add water for your pets"
  - "**Don't ration** drinking water: drink what you need, find more"
---

# 💧 How much water to store

## Quick rule

**4 litres per person per day** for drinking and basic hygiene
(Ready.gov's 1 US gallon ≈ 3.8 L, rounded up).

**At least 3 days (72 hours)**, as the EU recommends. More if you have room. <!-- picto: none -->

### Why 4 litres and not less?

| Figure | From | What it covers |
|---|---|---|
| **2.5–3 L** | WHO and Sphere Handbook | Drinking and food only, to **survive** (mild climate, at rest) |
| 2–3 L | Some European countries (e.g. Switzerland: 3 L) | Drinking and cooking, **no** hygiene |
| **~4 L** | Ready.gov (FEMA, US) | Drinking + **basic hygiene** |
| 15 L | Sphere Handbook | Humanitarian minimum with hygiene and cooking, once supply arrives |

We use **4 L**: it leaves room for heat, effort and handwashing. <!-- picto: water -->
If you can't store that much, keep **at least 3 L per person per day just for drinking**
and plan how to [make more water safe](potabilizar.md).

## Calculator

```calculator
id: agua-litros
inputs:
  - key: personas
    label: People
    default: 1
    min: 1
  - key: mascotas
    label: Pets
    default: 0
    min: 0
  - key: litros_mascota
    label: Litres per pet per day
    default: 1
    min: 0
    step: 0.5
    hint: "A 20 kg dog ≈ 1 L. Ask your vet."
  - key: dias
    label: Days
    default: 3
    min: 1
constants:
  litros_persona: 4
formula: (personas * litros_persona + mascotas * litros_mascota) * dias
output:
  key: litros
  label: Litres to store
  round: up
  unit: L
```

| People | Days | Litres |
|---|---|---|
| 1 | 3 | **12 L** |
| 2 | 3 | **24 L** |
| 4 | 3 | **48 L** |
| 4 | 7 | **112 L** |
| 4 + medium dog | 3 | **51 L** |

## Store more if…

- It's very hot: **needs can double**. <!-- picto: hot -->
- There are children, nursing mothers or sick people.

## How to store it

1. Best: sealed **commercially bottled water**.
2. Filling your own: food-grade containers, clean, tightly closed. <!-- picto: none -->
3. Keep it **cool and dark**, away from fuel and chemicals.
4. Water you bottled yourself: **replace every 6 months**. Commercial: by its date.
5. Write the date on every container.

<!-- Verified 17 Nov 2026: Ready.gov (Water) says "Never ration drinking water unless ordered to do so by authorities". Pets: AAHA 2024 (maintenance 60 ml/kg/day dog, 40 cat) and Merck Veterinary Manual (30 × kg + 70 ml/day): 20 kg dog ≈ 0.7–1.2 L. -->

## ⚠️ Don't

- Don't reuse containers that held bleach, chemicals or fuel.
- Don't count on the tap: in an outage it may be contaminated or stop.
- Don't ration drinking water (unless authorities tell you to): drink what
  you need today and look for more tomorrow.

➕ More in Packs: *Appropedia*.
