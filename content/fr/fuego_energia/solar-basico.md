---
id: fuego_energia-solar-basico
category: fuego_energia
type: calculator
priority: P2
read_time: 4
title: Petite installation solaire 12 V
tags: [solaire, panneau, batterie, 12 V, régulateur, Wh, Ah, calculateur, autonomie]
review: sourced
sources:
  - Penn State, AE 868 Commercial Solar Electric Systems — Stand-alone system sizing (consulté en 2026)
  - "NREL — PVWatts Version 5 Manual (2014) : pertes du système par défaut 14 %"
  - Morningstar Corp. — Basic System Sizing Design Concepts (2022)
  - Commission européenne, JRC — PVGIS 5.2, irradiation mensuelle 2015–2020 (consulté en 2026)
  - Victron Energy — Wiring Unlimited et fiches de batteries LiFePO4 12,8 V Smart (consulté en 2026)
  - Renogy — Connecting the battery before solar panels (consulté en 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# ☀️ Petite installation solaire 12 V

Un panneau, un **régulateur**, une batterie et des appareils en 12 V (lampes LED, <!-- picto: solar_panel -->
radio, chargeur USB). Pour avoir un peu de lumière et charger les téléphones sans réseau.

![Schéma : panneau, régulateur, batterie et consommations](../../_assets/fuego_energia/solar-12v.svg)

## 1. Calculez ce que vous consommez par jour (Wh)

**Watts × heures d'utilisation = Wh.** Les watts sont sur l'étiquette. <!-- picto: none -->

| Appareil | Exemple | Wh/jour |
|---|---|---|
| Charge d'un téléphone | Batterie de 4.000 mAh (≈ 15 Wh) | **~15–20** |
| Ampoule LED 12 V de 5 W | 4 heures | **20** |
| Radio de 2 W | 3 heures | **6** |
| Ordinateur portable de 50 W | 2 heures | **100** |

Additionnez tout. Exemple : 2 téléphones + 2 lampes 4 h + radio ≈ **90 Wh/jour**. <!-- picto: none -->

## 2. Calculateur : panneau

```calculator
id: solar-panel-w
inputs:
  - key: wh
    label: Consommation (Wh par jour)
    default: 90
    min: 1
  - key: hsp
    label: Heures de soleil de pointe
    default: 2.5
    min: 0.5
    step: 0.5
    hint: "Du pire mois, pas les heures de jour. L'hiver : très peu."
constants:
  rendimiento: 0.7
formula: wh / (hsp * rendimiento)
output:
  key: w
  label: Panneau nécessaire
  round: up
  unit: W
```

**Heures de soleil de pointe** = heures équivalentes à plein soleil. Une journée d'hiver <!-- picto: none -->
avec 9 h de jour peut ne donner que **1–3**. Calculez avec le **pire mois** où vous
l'utiliserez.

| Lieu (panneau incliné comme la latitude) | Décembre | Juin |
|---|---|---|
| Séville | ~4,5 | ~7 |
| Madrid | ~4 | ~7 |
| La Corogne | ~2,7 | ~5 |
| Berlin | ~1,4 | ~5 |

Ce sont des **moyennes** : certaines semaines nuageuses sont bien pires. C'est pourquoi le calculateur
part de 2,5.

Le **0,7** du calcul regroupe les pertes de l'installation (~14 %) et ce qui <!-- picto: none -->
se perd à la charge et à la décharge de la batterie (~20 % pour le plomb).

## 3. Calculateur : batterie

```calculator
id: solar-bateria-ah
inputs:
  - key: wh
    label: Consommation (Wh par jour)
    default: 90
    min: 1
  - key: dias
    label: Jours sans soleil à tenir
    default: 3
    min: 1
    hint: "3–5 jours est habituel."
  - key: dod
    label: Décharge maximale (%)
    default: 50
    min: 20
    max: 90
    step: 10
    hint: "Plomb-acide ou AGM : 50. Lithium LiFePO4 : 80."
constants:
  voltios: 12
formula: wh * dias / (voltios * dod / 100)
output:
  key: ah
  label: Batterie de 12 V
  round: up
  unit: Ah
```

| Consommation | Panneau (2,5 h de soleil) | Batterie plomb, 3 jours |
|---|---|---|
| 50 Wh | ~29 W | ~25 Ah |
| 90 Wh | ~52 W | ~45 Ah |
| 200 Wh | ~115 W | ~100 Ah |

La décharge maximale (50 % plomb, 80 % lithium) est ce que recommandent les <!-- picto: none -->
fabricants : décharger moins prolonge la vie de la batterie.

## 4. Montage

1. Panneau **orienté plein sud** (dans l'hémisphère nord ; vers le nord dans le sud), <!-- picto: solar_panel -->
   incliné à peu près **comme votre latitude**, **sans aucune ombre**.
2. **Toujours** un **régulateur de charge** entre le panneau et la batterie. Connectez
   **d'abord la batterie** au régulateur, puis le panneau.
3. Un **fusible** sur le câble positif, **le plus près possible** de la batterie.
4. Câbles **courts et gros** : à 12 V, un câble fin chauffe et perd
   beaucoup d'énergie.
5. Batterie au plomb : dans un endroit **ventilé** (elle dégage de l'hydrogène en charge) et <!-- picto: none -->
   **hors du logement** si possible.

Pour démonter, à l'envers : **d'abord le panneau**, puis la batterie. Si le manuel
de votre régulateur dit autre chose, c'est le manuel qui fait foi.

## ⚠️ À ne pas faire

- Connecter le panneau **directement** à la batterie sans régulateur.
- Faire un **court-circuit** aux bornes : une batterie de voiture fait fondre une clé
  et brûle.
- Décharger complètement une batterie au plomb : elle s'abîme en quelques cycles.
- Charger des batteries au lithium **en dessous de 0 °C** (certaines, en dessous de
  5 °C : voyez leur fiche) ni si elles sont gonflées.
- Fumer ou faire des étincelles près de batteries au plomb en charge.

Plus : [Batteries et solaire](baterias-y-solar.md) ·
[Charger le téléphone sans réseau](cargar-movil-sin-red.md) ·
[Économiser la batterie](ahorrar-bateria.md).

➕ Plus d'infos dans Packs : *Appropedia*.
