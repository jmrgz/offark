---
id: huerto_animales-cultivos-caloricos
category: huerto_animales
type: calculator
priority: P2
read_time: 3
title: Cultures qui apportent des calories
tags: [potager, calories, kcal, pomme de terre, patate douce, haricots, maïs, courge, surface, calculateur]
review: sourced
sources:
  - "FAO — FAOSTAT, rendements moyens mondiaux 2024 (via Our World in Data) : pomme de terre 22,9 t/ha, maïs 5,8 t/ha, haricot sec 0,9 t/ha"
  - Mississippi State University Extension — Vegetable Gardens, Planting Guide (récolte moyenne par 30 m de rang et jours jusqu'à la récolte) (consulté en 2026)
  - "Iowa State University Extension — All About Beans (haricot sec : 70–110 jours) (consulté en 2026)"
  - Mississippi State University Extension — Sweet potatoes (rangs à 90–120 cm) et P2905 Growing pumpkins (rangs à 1,2–2,4 m) (consulté en 2026)
  - Michigan State University Extension — Are we interpreting corn hybrid maturity ratings correctly? (jours réels jusqu'à la maturité du grain) (consulté en 2026)
  - USDA — FoodData Central (kcal pour 100 g à l'état cru)
  - "Projet Sphère — Manuel Sphère (2018) : 2 100 kcal par personne et par jour"
usb:
  - zim: appropedia_en_all_maxi
---

# 🥔 Cultures qui apportent des calories

Les laitues et les tomates donnent des vitamines, mais **ne nourrissent pas**. Si le potager doit <!-- picto: food -->
nourrir, plantez surtout **pomme de terre, patate douce, maïs, haricot sec et courge**.

## 1. Comparatif

| Culture | kg par m² (moyenne) | kcal pour 100 g | **kcal par m²** | Jours jusqu'à la récolte |
|---|---|---|---|---|
| **Pomme de terre** | ~2,3 | 77 | **~1.750** | ~100 (précoces 70–90) |
| **Maïs** (grain sec) | ~0,6 | 365 | **~2.100** | ~120–145 |
| **Patate douce** | ~1,5 | 86 | **~1.300** | ~120 |
| **Courge** d'hiver | ~0,8 | ~45 | **~350** | ~90 |
| **Haricot sec** | ~0,1 | 347 | **~300** | 70–110 |

Patate douce et courge : récolte par rang de Mississippi State, avec des rangs à ~1 m <!-- picto: none -->
(patate douce) et ~1,8 m (courge). Le maïs à grain met plus de temps que le maïs doux : jusqu'à
ce que le grain mûrisse sur la plante.

- Ce sont des **moyennes mondiales**, avec engrais et arrosage. Dans un potager sans engrais, avec <!-- picto: none -->
  des ravageurs ou peu d'eau, comptez sur **la moitié ou moins**.
- La **pomme de terre** donne beaucoup d'énergie **en peu de temps** : c'est le pari le plus sûr.
- Le **haricot** donne peu de calories par m², mais apporte des **protéines** et améliore la
  terre. Associez-le au maïs ou à la pomme de terre.
- La courge et la patate douce **se gardent des mois** sans réfrigérateur
  ([Conserver la récolte](conservar-cosecha.md)).

## 2. Calculateur : surface nécessaire

```calculator
id: huerto-m2-calorias
inputs:
  - key: personas
    label: Personnes
    default: 1
    min: 1
  - key: parte
    label: "% des calories que fournira le potager"
    default: 50
    min: 5
    max: 100
    step: 5
    hint: "Le reste, du garde-manger, des animaux, etc."
  - key: kcal_m2
    label: kcal par m² et par an
    default: 1000
    min: 200
    step: 100
    hint: "1.000 = prudent pour un potager familial avec pomme de terre et maïs. Voir le tableau."
constants:
  kcal_persona_ano: 766500
formula: ceil(personas * kcal_persona_ano * parte / 100 / kcal_m2)
output:
  key: m2
  label: Surface cultivée
  unit: m²
```

Le calcul : **2 100 kcal × 365 jours** par personne (norme Sphère), une récolte par an.

| Personnes | 50 % des calories | 100 % des calories |
|---|---|---|
| 1 | **~380 m²** | ~770 m² |
| 2 | ~770 m² | ~1.530 m² |
| 4 | ~1.530 m² | ~3.070 m² |

C'est **beaucoup de terrain** et beaucoup de travail. Commencez petit et agrandissez peu à peu.

## 3. Conseils

1. Semez à la bonne période ([Calendrier des semis](calendario-siembra.md)). <!-- picto: plant -->
2. Fertilisez avec du **compost** ([Compost](compost.md)) : cela double facilement la récolte.
3. Gardez des **graines** des meilleures plantes ([Garder des graines](guardar-semillas.md)).
4. Si le maïs est votre base, mangez-le avec des **haricots** et d'autres aliments : le maïs seul
   cause des carences (pellagre).

## ⚠️ À ne pas faire

- Manger les parties **vertes** de la pomme de terre, ni ses feuilles ou ses fruits.
- Compter sur la récolte **avant de l'avoir** : grêle, ravageurs ou sécheresse peuvent
  la ruiner. Gardez le garde-manger.
- Manger des haricots secs **crus ou peu cuits** : faites-les bien bouillir.

Voir aussi : [Cultiver des pommes de terre](patatas.md) · [Blé et autres céréales](trigo-y-cereales.md) · [Démarrer un potager](empezar-huerto.md) · [Rations](../comida/raciones.md).

➕ Plus d'infos dans Packs : *Appropedia*.
