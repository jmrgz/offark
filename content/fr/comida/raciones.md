---
id: comida-raciones
category: comida
type: calculator
priority: P1
read_time: 3
title: Rations
tags: [nourriture, rations, calories, kcal, calculateur, réserve, rationner]
review: sourced
sources:
  - "Projet Sphère — Manuel Sphère, norme de sécurité alimentaire (2018) : 2 100 kcal par personne et par jour"
  - "Global Food Security Cluster — Handbook: Humanitarian and technical standards (consulté en 2026)"
  - FEMA / Croix-Rouge américaine — Food and Water in an Emergency, FEMA 477 (2004)
  - "USDA — FoodData Central (kcal/100 g à cru : riz blanc 365, pâtes sèches 371, lentilles 352)"
usb:
  - zim: appropedia_en_all_maxi
  - zim: usda-2015_en
---

# 🍲 Rations

## Règle rapide

**2 100 kcal par personne et par jour.** C'est le chiffre qu'utilisent les organisations <!-- picto: food -->
humanitaires (norme Sphère) pour planifier en situation d'urgence. C'est une **moyenne** :
les jeunes enfants ont besoin de moins ; ceux qui font un travail physique dur ou ont froid, de plus.

## Calculateur : calories

```calculator
id: comida-kcal
inputs:
  - key: personas
    label: Personnes
    default: 1
    min: 1
  - key: dias
    label: Jours
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal par personne et par jour
    default: 2100
    min: 1000
    step: 100
    hint: "2 100 = moyenne en situation d'urgence (Sphère)."
formula: personas * dias * kcal_persona
output:
  key: kcal
  label: Calories totales
  round: up
  unit: kcal
```

## Calculateur : nourriture sèche

Équivalent en aliments secs comme le riz, les pâtes ou les légumineuses <!-- picto: food -->
(**≈ 350 kcal pour 100 g**, non cuits).

```calculator
id: comida-kg-seco
inputs:
  - key: personas
    label: Personnes
    default: 1
    min: 1
  - key: dias
    label: Jours
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal par personne et par jour
    default: 2100
    min: 1000
    step: 100
constants:
  kcal_por_kg: 3500
formula: ceil(personas * dias * kcal_persona / kcal_por_kg * 10) / 10
output:
  key: kg
  label: Kilos de nourriture sèche
  unit: kg
  decimals: 1
```

| Personnes | Jours | kcal | Nourriture sèche |
|---|---|---|---|
| 1 | 3 | 6 300 | **1,8 kg** |
| 2 | 3 | 12 600 | **3,6 kg** |
| 4 | 3 | 25 200 | **7,2 kg** |
| 4 | 14 | 117 600 | **33,6 kg** |

C'est seulement de l'**énergie** : associez céréales et légumineuses, conserves de poisson ou de viande, <!-- picto: none -->
huile, fruits à coque et fruits pour avoir des protéines et des vitamines.

<!-- Vérifié le 17 nov 2026 dans USDA FoodData Central : riz blanc cru 365 (fdcId 169756), pâtes sèches 371 (169736), lentilles crues 352 (172420) kcal/100 g. 350 est une moyenne prudente. -->

## Si la nourriture vient à manquer

- Avec **peu d'activité**, une personne en bonne santé tient longtemps avec **la <!-- picto: food -->
  moitié** de ce qu'elle mange normalement.
- La nourriture **peut se rationner** ; l'**eau, non**.
- **Ne rationnez pas** les **enfants ni les femmes enceintes**.
- Faites au moins **un repas complet** par jour.
- Avec peu d'eau : **évitez le salé** et mangez des conserves avec beaucoup de liquide.

Garde-manger : voir [Garde-manger de base](despensa-basica.md). <!-- picto: none -->

## ⚠️ À ne pas faire

- Ne réduisez pas la nourriture de ceux qui font un travail physique (porter, creuser, soigner).
- Ne mangez pas de nourriture douteuse pour ne pas la jeter : voir
  [Conserver sans réfrigérateur](conservar-sin-nevera.md).

➕ Plus d'infos dans Packs : *Appropedia* et *USDA*.
