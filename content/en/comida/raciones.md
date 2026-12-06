---
id: comida-raciones
category: comida
type: calculator
priority: P1
read_time: 3
title: Rations
tags: [food, rations, calories, kcal, calculator, stockpile, rationing]
review: sourced
sources:
  - "Sphere Project — Sphere Handbook, food security standard (2018): 2,100 kcal per person per day"
  - "Global Food Security Cluster — Handbook: Humanitarian and technical standards (accessed 2026)"
  - FEMA / American Red Cross — Food and Water in an Emergency, FEMA 477 (2004)
  - "USDA — FoodData Central (kcal/100 g raw: white rice 365, dry pasta 371, lentils 352)"
usb:
  - zim: appropedia_en_all_maxi
  - zim: usda-2015_en
---

# 🍲 Rations

## Quick rule

**2,100 kcal per person per day.** This is the figure humanitarian agencies <!-- picto: food -->
use (Sphere standard) to plan in emergencies. It's an **average**: small
children need less; people doing hard physical work or exposed to cold, more.

## Calculator: calories

```calculator
id: comida-kcal
inputs:
  - key: personas
    label: People
    default: 1
    min: 1
  - key: dias
    label: Days
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal per person per day
    default: 2100
    min: 1000
    step: 100
    hint: "2,100 = emergency average (Sphere)."
formula: personas * dias * kcal_persona
output:
  key: kcal
  label: Total calories
  round: up
  unit: kcal
```

## Calculator: dry food

Equivalent in dry staples such as rice, pasta or dried beans <!-- picto: food -->
(**≈ 350 kcal per 100 g**, uncooked).

```calculator
id: comida-kg-seco
inputs:
  - key: personas
    label: People
    default: 1
    min: 1
  - key: dias
    label: Days
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal per person per day
    default: 2100
    min: 1000
    step: 100
constants:
  kcal_por_kg: 3500
formula: ceil(personas * dias * kcal_persona / kcal_por_kg * 10) / 10
output:
  key: kg
  label: Kilos of dry food
  unit: kg
  decimals: 1
```

| People | Days | kcal | Dry food |
|---|---|---|---|
| 1 | 3 | 6,300 | **1.8 kg** |
| 2 | 3 | 12,600 | **3.6 kg** |
| 4 | 3 | 25,200 | **7.2 kg** |
| 4 | 14 | 117,600 | **33.6 kg** |

That's **energy** only: combine grains with beans, canned fish or meat, oil, <!-- picto: none -->
nuts and fruit to get protein and vitamins.

<!-- Verified 17 Nov 2026 in USDA FoodData Central: raw white rice 365 (fdcId 169756), dry pasta 371 (169736), raw lentils 352 (172420) kcal/100 g. 350 is a cautious average. -->

## If food runs low

- With **little activity**, a healthy person can manage for a long time on <!-- picto: food -->
  **half** their usual food.
- Food **can be rationed**; **water can't**.
- **Don't ration** food for **children or pregnant women**.
- Have at least **one full meal** a day.
- If water is short: **avoid salty food** and eat canned food with lots of liquid.

Pantry: see [Basic pantry](despensa-basica.md). <!-- picto: none -->

## ⚠️ Don't

- Don't cut food for people doing physical work (carrying, digging, caring).
- Don't eat doubtful food to avoid waste: see
  [Food without a fridge](conservar-sin-nevera.md).

➕ More in Packs: *Appropedia* and *USDA*.
