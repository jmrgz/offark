---
id: huerto_animales-cultivos-caloricos
category: huerto_animales
type: calculator
priority: P2
read_time: 3
title: Crops that give calories
tags: [garden, calories, kcal, potato, sweet potato, beans, maize, corn, squash, area, calculator]
review: sourced
sources:
  - "FAO — FAOSTAT, world average yields 2024 (via Our World in Data): potato 22.9 t/ha, maize 5.8 t/ha, dry beans 0.9 t/ha"
  - Mississippi State University Extension — Vegetable Gardens, Planting Guide (average yield per 100 ft of row and days to harvest) (accessed 2026)
  - "Iowa State University Extension — All About Beans (dry beans: 70–110 days) (accessed 2026)"
  - Mississippi State University Extension — Sweet potatoes (rows 3–4 ft apart) and P2905 Growing pumpkins (rows 4–8 ft apart) (accessed 2026)
  - Michigan State University Extension — Are we interpreting corn hybrid maturity ratings correctly? (actual days to grain maturity) (accessed 2026)
  - USDA — FoodData Central (kcal per 100 g, raw)
  - "Sphere Project — Sphere Handbook (2018): 2,100 kcal per person per day"
usb:
  - zim: appropedia_en_all_maxi
---

# 🥔 Crops that give calories

Lettuce and tomatoes give vitamins, but they **don't fill you up**. If the <!-- picto: food -->
garden has to feed you, grow mostly **potatoes, sweet potatoes, maize, dry
beans and squash**.

## 1. Comparison

| Crop | kg per m² (average) | kcal per 100 g | **kcal per m²** | Days to harvest |
|---|---|---|---|---|
| **Potato** | ~2.3 | 77 | **~1,750** | ~100 (early varieties 70–90) |
| **Maize / corn** (dry grain) | ~0.6 | 365 | **~2,100** | ~120–145 |
| **Sweet potato** | ~1.5 | 86 | **~1,300** | ~120 |
| **Winter squash** | ~0.8 | ~45 | **~350** | ~90 |
| **Dry beans** | ~0.1 | 347 | **~300** | 70–110 |

Sweet potato and squash: yield per row from Mississippi State, with rows ~1 m <!-- picto: none -->
(sweet potato) and ~1.8 m (squash) apart. Grain maize takes longer than sweet
corn: until the grain ripens on the plant.

- These are **world averages**, with fertiliser and irrigation. In a garden <!-- picto: none -->
  without fertiliser, with pests or little water, expect **half or less**.
- **Potatoes** give a lot of energy **in a short time**: the safest bet.
- **Beans** give few calories per m², but they provide **protein** and improve
  the soil. Combine them with maize or potatoes.
- Squash and sweet potatoes **keep for months** without a fridge
  ([Storing the harvest](conservar-cosecha.md)).

## 2. Calculator: area needed

```calculator
id: huerto-m2-calorias
inputs:
  - key: personas
    label: People
    default: 1
    min: 1
  - key: parte
    label: "% of calories from the garden"
    default: 50
    min: 5
    max: 100
    step: 5
    hint: "The rest from the pantry, animals, etc."
  - key: kcal_m2
    label: kcal per m² per year
    default: 1000
    min: 200
    step: 100
    hint: "1,000 = cautious for a home plot of potatoes and maize. See table."
constants:
  kcal_persona_ano: 766500
formula: ceil(personas * kcal_persona_ano * parte / 100 / kcal_m2)
output:
  key: m2
  label: Area to grow
  unit: m²
```

Basis: **2,100 kcal × 365 days** per person (Sphere standard), one harvest a
year.

| People | 50% of calories | 100% of calories |
|---|---|---|
| 1 | **~380 m²** | ~770 m² |
| 2 | ~770 m² | ~1,530 m² |
| 4 | ~1,530 m² | ~3,070 m² |

That's **a lot of land** and a lot of work. Start small and expand.

## 3. Tips

1. Sow at the right time ([Planting calendar](calendario-siembra.md)). <!-- picto: plant -->
2. Feed the soil with **compost** ([Compost](compost.md)): it can easily double
   the harvest.
3. Save **seed** from the best plants ([Saving seeds](guardar-semillas.md)).
4. If maize is your staple, eat it with **beans** and other foods: maize alone
   causes deficiency (pellagra).

## ⚠️ Don't

- Eat **green** parts of potatoes, or their leaves or fruit.
- Count on the harvest **before you have it**: hail, pests or drought can ruin
  it. Keep your pantry stocked.
- Eat dried beans **raw or undercooked**: boil them well.

More: [Growing potatoes](patatas.md) · [Wheat and other grains](trigo-y-cereales.md) · [Starting a vegetable garden](empezar-huerto.md) · [Rations](../comida/raciones.md).

➕ More in Packs: *Appropedia*.
