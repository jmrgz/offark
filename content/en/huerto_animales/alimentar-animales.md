---
id: huerto_animales-alimentar-animales
category: huerto_animales
type: calculator
priority: P2
read_time: 3
title: Feeding animals without bought feed
tags: [hay, feed, fodder, pasture, winter, goats, sheep, cows, rabbits, calculator, livestock]
review: sourced
sources:
  - "University of Maine Cooperative Extension — Bulletin 2263, hay and forage for the winter (accessed 2026)"
  - "NDSU Extension — Preventing Hay Fires Due to Excessive Moisture (accessed 2026)"
  - "NDSU Extension — Properly curing hay is crucial for forage quality (accessed 2026)"
  - "Merck Veterinary Manual — Bloat in Ruminants (accessed 2026)"
  - "Merck Veterinary Manual — Grain Overload in Ruminants (accessed 2026)"
  - "WHO — Mycotoxins (accessed 2026)"
usb:
  - zim: offark_farm_en#files/pc-m0011-poultry.pdf
  - zim: offark_farm_en#files/pc-r0041-rabbits.pdf
  - zim: appropedia_en_all_maxi
---

# 🌾 Feeding animals without bought feed

If feed can't be bought, your animals depend on **pasture in summer and hay in winter**. Work out **before winter** how much you need: if there isn't enough, fewer animals is better than watching them go hungry. <!-- picto: none -->

## 1. Who can live on what

| Animal | On grass, leaves and hay alone |
|---|---|
| **Sheep, goat, cow** | **Yes**. With young or in milk they need very good hay or some grain |
| **Rabbit** | **Almost**: always hay, plus leaves and roots |
| **Chicken, duck** | **No**: they need grain and protein. They find some of it by scratching about |
| **Pig** | **No**: it needs grain, roots and protein |

## 2. Hay calculator

```calculator
id: heno-invierno
inputs:
  - key: animales
    label: Animals
    default: 4
    min: 1
  - key: peso
    label: Weight of each one (kg)
    default: 60
    min: 1
    hint: "Sheep or goat: 50–80. Cow: 450–600."
  - key: dias
    label: Days without pasture
    default: 120
    min: 1
constants:
  parte_peso: 0.025
  materia_seca: 0.9
  perdidas: 1.15
formula: ceil(animales * peso * dias * parte_peso / materia_seca * perdidas)
output:
  key: heno
  label: Hay needed
  unit: kg
```

The sum: each animal eats **2.5% of its weight** a day in dry matter, and 15% is lost in storage and feeding. Four 60 kg sheep for 120 days: about **920 kg**. <!-- picto: none -->

## 3. Making hay by hand

1. Mow when the grass starts to form **seed heads**: later it has more stem and feeds less. <!-- picto: none -->
2. Choose several days of **sun and some wind**. <!-- picto: none -->
3. Spread it in a thin layer and **turn it** once or twice a day. <!-- picto: none -->
4. It is ready when it rustles and the stems snap when bent. It should have **less than 20% moisture**. <!-- picto: none -->
5. Store it under a roof, raised off the ground on poles or pallets. <!-- picto: none -->

## 4. ⚠️ Damp hay catches fire by itself

- Stored damp, it heats up inside and can **catch fire**, above all in the first **6 weeks**. <!-- picto: none -->
- Push your hand or an iron bar into the stack: if it comes out **very hot** or smells of caramel or smoke, it is dangerous. <!-- picto: none -->
- Above **65 °C**, check it often. At **80 °C** or with smoke, **don't move it**: when air gets in, it burns. Get away and warn others. <!-- picto: none -->
- Don't store it against the house or where the animals sleep. <!-- picto: none -->

## 5. Change food slowly

1. Change their food **little by little**, over one or two weeks. <!-- picto: none -->
2. Before turning them out onto **clover or alfalfa**, give them hay. Safest is pasture that is half clover, half grass. <!-- picto: none -->
3. Keep grain **locked up**: gorging on wheat, barley or maize can kill a cow, sheep or goat. <!-- picto: none -->

## ⚠️ Don't

- Give **mouldy** hay or grain: it poisons the animals, and some toxins pass into the milk. <!-- picto: none -->
- Give **hedge and garden** trimmings: yew, oleander and rhododendron kill. <!-- picto: none -->
- Throw pigs or chickens **scraps with meat**. <!-- picto: none -->

More: [Sheep](ovejas-basico.md) · [Goats](cabras-basico.md) · [Rabbits](conejos-basico.md) · [Wheat and other grains](trigo-y-cereales.md).

➕ More in Packs: *Appropedia*.
