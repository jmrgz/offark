---
id: huerto_animales-alimentar-animales
category: huerto_animales
type: calculator
priority: P2
read_time: 3
title: Nourrir les animaux sans aliments achetés
tags: [foin, aliments, fourrage, pâturage, hiver, chèvres, moutons, vaches, lapins, calculateur, élevage]
review: sourced
sources:
  - "University of Maine Cooperative Extension — Bulletin 2263, hay and forage for the winter (consulté en 2026)"
  - "NDSU Extension — Preventing Hay Fires Due to Excessive Moisture (consulté en 2026)"
  - "NDSU Extension — Properly curing hay is crucial for forage quality (consulté en 2026)"
  - "Merck Veterinary Manual — Bloat in Ruminants (consulté en 2026)"
  - "Merck Veterinary Manual — Grain Overload in Ruminants (consulté en 2026)"
  - "WHO — Mycotoxins (consulté en 2026)"
usb:
  - zim: offark_farm_en#files/pc-m0011-poultry.pdf
  - zim: offark_farm_en#files/pc-r0041-rabbits.pdf
  - zim: appropedia_en_all_maxi
---

# 🌾 Nourrir les animaux sans aliments achetés

Si l'on ne peut plus acheter d'aliments, vos animaux dépendent **de l'herbe en été et du foin en hiver**. Calculez **avant l'hiver** ce qu'il vous faut : s'il en manque, mieux vaut avoir moins d'animaux que les voir souffrir de la faim. <!-- picto: none -->

## 1. Qui peut vivre de quoi

| Animal | Avec seulement de l'herbe, des feuilles et du foin |
|---|---|
| **Mouton, chèvre, vache** | **Oui**. Avec des petits ou en lait, il faut un très bon foin ou un peu de céréales |
| **Lapin** | **Presque** : toujours du foin, plus des feuilles et des racines |
| **Poule, canard** | **Non** : il leur faut des céréales et des protéines. En grattant, ils en trouvent une partie |
| **Cochon** | **Non** : il lui faut des céréales, des tubercules et des protéines |

## 2. Calculateur de foin

```calculator
id: heno-invierno
inputs:
  - key: animales
    label: Animaux
    default: 4
    min: 1
  - key: peso
    label: Poids de chacun (kg)
    default: 60
    min: 1
    hint: "Mouton ou chèvre : 50–80. Vache : 450–600."
  - key: dias
    label: Jours sans pâturage
    default: 120
    min: 1
constants:
  parte_peso: 0.025
  materia_seca: 0.9
  perdidas: 1.15
formula: ceil(animales * peso * dias * parte_peso / materia_seca * perdidas)
output:
  key: heno
  label: Foin nécessaire
  unit: kg
```

Le calcul : chaque animal mange par jour **2,5 % de son poids** en matière sèche, et 15 % se perdent au stockage et à la distribution. Quatre moutons de 60 kg, 120 jours : environ **920 kg**. <!-- picto: none -->

## 3. Faire du foin à la main

1. Fauchez quand l'herbe commence à **monter en épis** : après, elle a plus de tiges et nourrit moins. <!-- picto: none -->
2. Choisissez plusieurs jours de **soleil avec un peu de vent**. <!-- picto: none -->
3. Étalez-la en couche mince et **retournez-la** une ou deux fois par jour. <!-- picto: none -->
4. Il est prêt quand il craque et que les tiges cassent en les pliant. Il doit contenir **moins de 20 % d'humidité**. <!-- picto: none -->
5. Rangez-le sous un toit, isolé du sol par des perches ou des palettes. <!-- picto: none -->

## 4. ⚠️ Le foin humide s'enflamme tout seul

- Rangé humide, il chauffe à l'intérieur et peut **prendre feu**, surtout dans les **6 premières semaines**. <!-- picto: none -->
- Enfoncez la main ou une barre de fer dans le tas : si elle ressort **très chaude**, ou s'il sent le caramel ou la fumée, c'est dangereux. <!-- picto: none -->
- Au-delà de **65 °C**, surveillez-le souvent. À **80 °C** ou s'il fume, **ne le déplacez pas** : l'air le ferait brûler. Éloignez-vous et prévenez. <!-- picto: none -->
- Ne le rangez pas contre la maison ni là où dorment les animaux. <!-- picto: none -->

## 5. Changer de nourriture, doucement

1. Changez la nourriture **petit à petit**, en une ou deux semaines. <!-- picto: none -->
2. Avant de les lâcher dans **du trèfle ou de la luzerne**, donnez du foin. Le plus sûr : une prairie moitié trèfle, moitié herbe. <!-- picto: none -->
3. Gardez les céréales **sous clé** : se gaver de blé, d'orge ou de maïs peut tuer une vache, un mouton ou une chèvre. <!-- picto: none -->

## ⚠️ À ne pas faire

- Donner du foin ou des céréales **moisis** : ils intoxiquent les animaux, et certaines toxines passent dans le lait. <!-- picto: none -->
- Donner des tailles de **haies et de jardin** : if, laurier-rose et rhododendron tuent. <!-- picto: none -->
- Jeter aux cochons ou aux poules des **restes avec de la viande**. <!-- picto: none -->

Voir aussi : [Moutons](ovejas-basico.md) · [Chèvres](cabras-basico.md) · [Lapins](conejos-basico.md) · [Blé et autres céréales](trigo-y-cereales.md).

➕ Plus d'infos dans Packs : *Appropedia*.
