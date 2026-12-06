---
id: agua-cloro-para-depositos
category: agua
type: guide
priority: P1
read_time: 3
title: Bleach for jerrycans, drums and tanks
tags: [water, bleach, chlorine, tank, drum, jerrycan, dose, hypochlorite, calculator]
review: cross-checked
sources:
  - CDC — Making Water Safe in an Emergency, 5–9 % bleach table (accessed 2026)
  - EPA — Emergency Disinfection of Drinking Water (accessed 2026)
  - CDC — Creating and Storing an Emergency Water Supply, disinfecting containers (accessed 2026)
card:
  - "Bleach **with no scent or detergent**, ideally labelled for drinking water"
  - "5–6 %: **2.5 ml per 20 L** · **25 ml per 200 L drum**"
  - "Cloudy, coloured or very cold water: **double it**"
  - "Stir and wait **30 min**: it should smell slightly of chlorine"
  - "No smell: repeat the dose and wait **15 min** more"
  - "Containers: 1 teaspoon of bleach in 1 L of water, shake and empty"
---

# 💧 Bleach for jerrycans, drums and tanks

To treat **a lot of water at once**: a 20 L jerrycan, a drum or the house <!-- picto: water -->
tank. For a glass or a bottle, see [Make water safe to drink](potabilizar.md).

## 1. Which bleach

- **Unscented, no detergent**, and not "with bleach" or "gel": just sodium <!-- picto: none -->
  hypochlorite. Best if the label says **suitable for disinfecting drinking water**.
- Check the **%** on the label (or "g/L active chlorine": 50 g/L ≈ 5 %). <!-- picto: none -->
- Bleach **loses strength** over the months and in heat. If it's old, trust <!-- picto: none -->
  the smell (step 3).

## 2. How much

| Water | Bleach 5–6 % | Bleach ~8 % |
|---|---|---|
| 1 L | 2 drops | 2 drops |
| 5 L | 0.6 ml (≈ 12 drops) | 0.45 ml (≈ 9 drops) |
| 10 L | 1.3 ml (≈ 25 drops) | 0.9 ml (≈ 18 drops) |
| 20 L (jerrycan) | **2.5 ml** (½ teaspoon) | 1.8 ml |
| 100 L | 13 ml (≈ 1 tablespoon) | 9 ml |
| 200 L (drum) | **25 ml** | 18 ml |
| 1,000 L (tank) | **130 ml** (≈ ½ glass) | 90 ml |

**Cloudy, coloured or very cold water: use double.** If it's cloudy, let it <!-- picto: none -->
settle and strain it first.

```calculator
id: lejia-deposito-ml
inputs:
  - key: litros
    label: Water to treat (L)
    default: 20
    min: 1
  - key: pct
    label: Bleach (% on the label)
    default: 5
    min: 1
    max: 15
    step: 0.5
  - key: turbia
    label: "Clear water = 1 · cloudy or cold = 2"
    default: 1
    min: 1
    max: 2
formula: litros * 0.7 / pct * turbia
output:
  key: ml
  label: Bleach to add
  unit: ml
  decimals: 1
```

## 3. How

1. Add the bleach and **stir** well (or shake the closed jerrycan). <!-- picto: none -->
2. Wait **30 minutes** covered. <!-- picto: time -->
3. Smell it: there should be **a slight chlorine smell**. <!-- picto: none -->
4. **No smell**: add the same dose again and wait **15 minutes** more. <!-- picto: time -->
5. Tastes too much of chlorine: pour it back and forth between clean containers <!-- picto: none -->
   several times and leave it uncovered for a few hours.

🧰 [Timer: 30 min](tool:temporizador?min=30&label=Bleach) <!-- picto: time -->

## 4. Disinfect containers before filling them

1. Wash the container and cap with soap and water, and rinse. <!-- picto: wash -->
2. Put **1 teaspoon (5 ml) of bleach in 1 L of water** inside, close and shake <!-- picto: none -->
   so it wets the whole inside.
3. Wait **30 seconds**, empty it and let it air-dry (or rinse with <!-- picto: none -->
   water that's already safe).

To store treated water: [Store water](almacenar-agua.md). <!-- picto: water -->

## 5. If you only have chlorine granules (calcium hypochlorite)

It's **very strong**: first make a **stock solution**. <!-- picto: none -->

1. Outdoors, wearing goggles: **1 heaped teaspoon (about 7 g)** in
   **7.5 L of water**. Stir until it dissolves. <!-- picto: goggles -->
2. To treat water: **1 part stock solution per 100 parts water** <!-- picto: none -->
   (a 250 ml glass for 25 L). Wait 30 minutes, as with bleach.
3. Keep the stock solution closed, in the dark, labelled and away from children. <!-- picto: none -->

## ⚠️ No

- Don't use bleach with **scent, detergent** or "multi-purpose", or **pool <!-- picto: none -->
  tablets** (they contain stabilisers and other products).
- Don't drop **dry** granules straight into the tank or mix them with <!-- picto: none -->
  acids, ammonia or other products: see [Chemicals you must not mix](../higiene/quimicos-que-no-se-mezclan.md).
- Bleach **doesn't remove** fuel, chemicals or metals.
- Don't add "a splash by eye": too little doesn't disinfect, and too much <!-- picto: none -->
  is harmful.
