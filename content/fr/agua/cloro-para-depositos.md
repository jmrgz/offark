---
id: agua-cloro-para-depositos
category: agua
type: guide
priority: P1
read_time: 3
title: Eau de Javel pour jerricans, fûts et cuves
tags: [eau, eau de Javel, chlore, cuve, fût, jerrican, dose, hypochlorite, calculateur]
review: cross-checked
sources:
  - CDC — Making Water Safe in an Emergency, tableau eau de Javel 5–9 % (consulté en 2026)
  - EPA — Emergency Disinfection of Drinking Water (consulté en 2026)
  - CDC — Creating and Storing an Emergency Water Supply, désinfecter les récipients (consulté en 2026)
card:
  - "Eau de Javel **sans parfum ni détergent**, de préférence adaptée à l'eau de boisson"
  - "5–6 % : **2,5 ml pour 20 L** · **25 ml pour un fût de 200 L**"
  - "Eau trouble, colorée ou très froide : **le double**"
  - "Remuez et attendez **30 min** : elle doit sentir un peu le chlore"
  - "Pas d'odeur : refaites la dose et attendez **15 min** de plus"
  - "Récipients : 1 cuillère à café d'eau de Javel dans 1 L d'eau, agitez et videz"
---

# 💧 Eau de Javel pour jerricans, fûts et cuves

Pour traiter **beaucoup d'eau à la fois** : un jerrican de 20 L, un fût ou la <!-- picto: water -->
cuve de la maison. Pour un verre ou une bouteille, voyez [Rendre l'eau potable](potabilizar.md).

## 1. Quelle eau de Javel

- **Sans parfum, sans détergent**, ni « gel » ni produit « à la Javel » : seulement de l'hypochlorite <!-- picto: none -->
  de sodium. De préférence si l'étiquette dit **adaptée à la désinfection de l'eau de boisson**.
- Regardez le **%** sur l'étiquette (ou « g/L de chlore actif » : 50 g/L ≈ 5 %). <!-- picto: none -->
- L'eau de Javel **perd de sa force** avec les mois et la chaleur. Si elle est vieille, fiez-vous <!-- picto: none -->
  à l'odeur (étape 3).

## 2. Combien

| Eau | Eau de Javel 5–6 % | Eau de Javel ~8 % |
|---|---|---|
| 1 L | 2 gouttes | 2 gouttes |
| 5 L | 0,6 ml (≈ 12 gouttes) | 0,45 ml (≈ 9 gouttes) |
| 10 L | 1,3 ml (≈ 25 gouttes) | 0,9 ml (≈ 18 gouttes) |
| 20 L (jerrican) | **2,5 ml** (½ cuillère à café) | 1,8 ml |
| 100 L | 13 ml (≈ 1 cuillère à soupe) | 9 ml |
| 200 L (fût) | **25 ml** | 18 ml |
| 1 000 L (cuve) | **130 ml** (≈ ½ verre) | 90 ml |

**Eau trouble, colorée ou très froide : mettez le double.** Si elle est trouble, laissez-la <!-- picto: none -->
reposer et filtrez-la avant.

```calculator
id: lejia-deposito-ml
inputs:
  - key: litros
    label: Eau à traiter (L)
    default: 20
    min: 1
  - key: pct
    label: Eau de Javel (% de l'étiquette)
    default: 5
    min: 1
    max: 15
    step: 0.5
  - key: turbia
    label: "Eau claire = 1 · trouble ou froide = 2"
    default: 1
    min: 1
    max: 2
formula: litros * 0.7 / pct * turbia
output:
  key: ml
  label: Eau de Javel à ajouter
  unit: ml
  decimals: 1
```

## 3. Comment

1. Versez l'eau de Javel et **remuez** bien (ou agitez le jerrican fermé). <!-- picto: none -->
2. Attendez **30 minutes**, couvert. <!-- picto: time -->
3. Sentez : il doit y avoir **une légère odeur de chlore**. <!-- picto: none -->
4. **Pas d'odeur** : remettez la même dose et attendez **15 minutes** de plus. <!-- picto: time -->
5. Trop de goût de chlore : transvasez-la plusieurs fois d'un récipient propre à un autre <!-- picto: none -->
   et laissez-la découverte quelques heures.

🧰 [Minuteur : 30 min](tool:temporizador?min=30&label=Javel) <!-- picto: time -->

## 4. Désinfecter les récipients avant de les remplir

1. Lavez le récipient et le bouchon à l'eau et au savon, puis rincez. <!-- picto: wash -->
2. Mettez dedans **1 cuillère à café (5 ml) d'eau de Javel dans 1 L d'eau**, fermez et agitez <!-- picto: none -->
   pour mouiller tout l'intérieur.
3. Attendez **30 secondes**, videz et laissez sécher à l'air (ou rincez avec <!-- picto: none -->
   de l'eau déjà potable).

Pour conserver l'eau traitée : [Stocker de l'eau](almacenar-agua.md). <!-- picto: water -->

## 5. Si vous n'avez que du chlore en granulés (hypochlorite de calcium)

C'est **très concentré** : préparez d'abord une **solution mère**. <!-- picto: none -->

1. En plein air, avec des lunettes : **1 cuillère à café bombée (environ 7 g)** dans
   **7,5 L d'eau**. Remuez jusqu'à dissolution. <!-- picto: goggles -->
2. Pour rendre l'eau potable : **1 volume de solution mère pour 100 d'eau** <!-- picto: none -->
   (un verre de 250 ml pour 25 L). Attendez 30 minutes, comme avec l'eau de Javel.
3. Gardez la solution mère fermée, à l'abri de la lumière, étiquetée et hors de portée des enfants. <!-- picto: none -->

## ⚠️ À ne pas faire

- N'utilisez pas d'eau de Javel **parfumée, avec détergent** ni « multi-usages », ni de **pastilles pour <!-- picto: none -->
  piscine** (elles contiennent des stabilisants et d'autres produits).
- Ne versez pas les granulés **secs** directement dans la cuve et ne les mélangez pas avec <!-- picto: none -->
  des acides, de l'ammoniaque ou d'autres produits : voir [Produits chimiques à ne pas mélanger](../higiene/quimicos-que-no-se-mezclan.md).
- L'eau de Javel **n'élimine pas** l'essence, les produits chimiques ni les métaux.
- Ne mettez pas « un petit coup au jugé » : trop peu ne désinfecte pas, et trop <!-- picto: none -->
  est nocif.
