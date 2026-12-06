---
id: fuego_energia-cables-y-fusibles-12v
category: fuego_energia
type: guide
priority: P2
read_time: 4
title: "Électricité 12 V : câbles, fusibles et connexions"
tags: [12 V, câble, section, fusible, batterie, convertisseur, connexions, tension, multimètre, calculateur]
review: cross-checked
sources:
  - Victron Energy — Wiring Unlimited (consulté en 2026)
  - "Blue Sea Systems — Circuit protection : fusible à moins de 18 cm de la batterie, selon ABYC E-11 (consulté en 2026)"
  - "Battery University — BU-903: How to Measure State-of-charge (consulté en 2026)"
  - Renogy — Connecting the battery before solar panels (consulté en 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Ampères = **watts ÷ 12**"
  - "En 12 V, un câble fin **chauffe et perd** : courts et épais"
  - "**Fusible** sur le positif, à **moins de 20 cm** de la batterie"
  - "Rouge **+**, noir **−** ; cosses serties, pas de ruban adhésif"
  - "Branchez le **+ d'abord**, le − en dernier ; débranchez à l'inverse"
  - "Onduleur en 230 V : **tue comme une prise murale**"
---

# 🔋 Électricité 12 V : câbles, fusibles et connexions

Avec une batterie 12 V (de voiture, de moto ou solaire), vous pouvez avoir lumière, radio et <!-- picto: battery -->
recharge des téléphones pendant des mois. Le 12 V ne donne pas de décharge dangereuse, mais un
**court-circuit** fait fondre le métal et **provoque des incendies**. Montage solaire :
[Petite installation solaire](solar-basico.md).

## 1. Quel courant

**Ampères = watts ÷ 12.** <!-- picto: none -->

| Appareil | Watts | Ampères en 12 V |
|---|---|---|
| Lampe LED | 5 | ~0,4 |
| Radio | 10 | ~0,8 |
| Chargeur USB double | 25 | ~2 |
| Réfrigérateur 12 V | 50 | ~4 |
| Onduleur avec ordinateur portable | 100 | ~9 |

## 2. Quel câble

```calculator
id: cable-12v-mm2
inputs:
  - key: metros
    label: Distance de la batterie à l'appareil (m, aller seulement)
    default: 3
    min: 0.1
    step: 0.5
  - key: amperios
    label: Courant (A)
    default: 5
    min: 0.1
    step: 0.5
    hint: "Watts ÷ 12."
formula: metros * amperios / 10
output:
  key: mm2
  label: Section minimale du câble (pour perdre ≤ 3 %)
  unit: mm²
  decimals: 1
```

Choisissez la section du commerce **égale ou supérieure** au résultat et qui supporte le courant : <!-- picto: none -->

| Section | Courant maximal (prudent) | Fusible courant |
|---|---|---|
| 1,5 mm² | 10 A | 7,5–10 A |
| 2,5 mm² | 16 A | 15 A |
| 4 mm² | 20 A | 20 A |
| 6 mm² | 30 A | 25–30 A |
| 10 mm² | 40 A | 40 A |
| 16 mm² | 60 A | 60 A |
| 25 mm² | 80 A | 80 A |
| 35 mm² | 100 A | 100 A |

## 3. Fusibles

1. Un **fusible sur le câble positif**, à **moins de 20 cm** de la batterie. <!-- picto: battery -->
2. Choisissez-le **un peu au-dessus** du courant normal (×1,25) et **en dessous** de ce
   que supporte le câble (tableau ci-dessus). <!-- picto: none -->
3. Chaque dérivation en câble plus fin a **son propre fusible**, plus petit. <!-- picto: none -->
4. Si un fusible saute, **cherchez la cause** avant de le changer, et mettez-en un du
   **même calibre**. <!-- picto: none -->

## 4. Connexions

1. **Rouge = positif (+), noir = négatif (−).** Marquez les câbles s'ils n'ont pas de couleur. <!-- picto: none -->
2. Raccords avec des **cosses serties** ou un domino, et gaine thermorétractable ou ruban
   isolant par-dessus. <!-- picto: tools -->
3. Sur la batterie, des **cosses à œillet** bien serrées. Une borne desserrée <!-- picto: battery -->
   chauffe.
4. Branchez le **positif d'abord** et le **négatif en dernier**. Pour débrancher, <!-- picto: none -->
   **le négatif d'abord**.
5. Mettez un **interrupteur général** ou coupe-batterie près de la batterie si possible. <!-- picto: battery -->
6. Fixez les câbles pour qu'ils ne frottent pas contre des arêtes métalliques. <!-- picto: none -->

## 5. Combien de charge reste-t-il ? (batterie au plomb)

Mesurez avec un multimètre **au repos** (2–3 heures sans charger ni consommer) : <!-- picto: battery -->

| Volts | Charge approximative |
|---|---|
| 12,7 | 100 % |
| 12,4 | 75 % |
| 12,2 | 50 % — **rechargez tout de suite** |
| 12,0 | 25 % |
| 11,9 ou moins | Vide : elle est en train de s'abîmer |

## 6. Batterie de voiture et convertisseurs 12 V → 230 V

- Avec la voiture : utilisez la prise allume-cigare (elle supporte souvent **10–15 A**, environ <!-- picto: car -->
  120–180 W) ou faites tourner le moteur un moment en plein air. Ne videz pas la batterie au point
  que la voiture ne démarre plus.
- **Onduleur** (12 V → 230 V) : ce qui en sort **tue comme une prise de la maison**. <!-- picto: danger -->
  Placez-le **près de la batterie** avec un câble épais et un fusible : un convertisseur de
  1 000 W tire **environ 90 A**.
- Pour charger téléphones et lampes, mieux vaut des **appareils 12 V ou USB** en direct : on <!-- picto: phone -->
  perd moins qu'avec un convertisseur.

## ⚠️ À ne pas faire

- Ne faites pas de **pont entre les bornes** avec des outils, bagues ou montres : <!-- picto: none -->
  retirez vos objets métalliques avant de travailler.
- Ne mettez pas de fusible **plus gros**, ni un clou ou du papier d'alu à sa place. <!-- picto: none -->
- Ne raccordez pas des câbles en les torsadant avec du ruban adhésif pour des courants élevés. <!-- picto: none -->
- N'utilisez pas de fil fin de lampe pour la batterie ou l'convertisseur. <!-- picto: none -->
- Ne chargez pas de batteries au plomb dans une pièce fermée ni près de flammes ou d'étincelles. <!-- picto: none -->

Plus : [Batteries et solaire](baterias-y-solar.md) · [Charger le téléphone sans réseau](cargar-movil-sin-red.md).

➕ Plus d'infos dans Packs : *Appropedia*.
