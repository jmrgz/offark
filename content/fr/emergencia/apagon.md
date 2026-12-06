---
id: emergencia-apagon
category: emergencia
type: guide
priority: P0
read_time: 2
title: Coupure de courant
tags: [coupure de courant, panne d'électricité, électricité, réfrigérateur, groupe électrogène, monoxyde]
review: cross-checked
sources:
  - Ready.gov — Power Outages
  - CDC — What to do during a power outage
  - USFA (FEMA) — Candle fire safety
card:
  - "**Lampes torches ou lampes à piles**, pas de bougies"
  - "**Débranchez** les appareils ; laissez une lampe allumée pour savoir quand le courant revient"
  - "**N'ouvrez pas** le réfrigérateur (~4 h) ni le congélateur plein (~48 h)"
  - "Appareils médicaux ou médicaments au froid : **lancez leur plan de secours**"
  - "Écoutez la radio à piles ou de la voiture"
  - "Groupe électrogène et barbecue **seulement dehors** : le monoxyde n'a pas d'odeur et tue"
---

# 🔦 Coupure de courant

```decision
start: q1
nodes:
  q1: { ask: "Le courant est-il déjà coupé ?", yes: now, no: soon }
  now:  { result: "Suivez les étapes ci-dessous." }
  soon: { result: "On vous a prévenu d'une coupure : préparez-vous avant.", guide: aviso-corte-de-luz }
```

## Maintenant

1. Utilisez des **lampes torches ou lampes à piles**, pas de bougies.
2. **Débranchez** les appareils et l'électronique : le courant peut revenir avec un pic. <!-- picto: charge -->
   Laissez une lampe allumée pour savoir quand il revient.
3. **N'ouvrez pas** le réfrigérateur ni le congélateur.
4. Si quelqu'un dépend d'un **appareil médical** électrique ou de médicaments au <!-- picto: doctor -->
   froid, lancez tout de suite son plan de secours.
5. Écoutez la radio (à piles ou de la voiture) pour savoir combien de temps ça va durer.

🧰 [Ouvrir la lampe torche](tool:linterna)

## Nourriture au froid

| Appareil (fermé) | Reste froid |
|---|---|
| Réfrigérateur | ~**4 heures** |
| Congélateur plein | ~**48 heures** |

Jetez la nourriture restée **à plus de 4 °C pendant plus de 2 heures**. <!-- picto: none -->
Dans le doute, jetez-la.

## Chaleur, lumière et cuisine sans risque

- Groupe électrogène **seulement en plein air**, à **6 m** ou plus des fenêtres, portes et <!-- picto: danger -->
  garages.
- Réchauds de camping et barbecues : **seulement dehors**.
- Si vous utilisez des bougies : sur un support stable, loin de ce qui brûle, et ne les
  laissez **jamais** allumées en quittant la pièce ou en dormant.

## ⚠️ Jamais

- Chauffer la maison avec le **four ou les feux de la cuisinière à gaz**.
- Groupe électrogène, barbecue ou brasero **à l'intérieur** de la maison, du garage ou d'une terrasse fermée :
  le **monoxyde de carbone** n'a pas d'odeur et tue.
- Vertiges, mal de tête ou nausées chez plusieurs personnes en même temps → **sortez à
  l'air libre** et lisez [monoxyde de carbone](../fuego_energia/monoxido-de-carbono.md).
