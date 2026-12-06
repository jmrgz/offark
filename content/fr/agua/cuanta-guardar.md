---
id: agua-cuanta-guardar
category: agua
type: calculator
priority: P0
read_time: 2
title: Quelle quantité d'eau stocker
tags: [eau, réserve, stocker, calculateur, 72 heures]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - FEMA / Ready.gov — Build a Kit
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130 (autosuffisance minimale de 72 h)
  - "Projet Sphère — Manuel Sphère (2018), norme d'approvisionnement en eau : survie 2,5–3 L/jour ; minimum 15 L/jour avec hygiène et cuisine"
  - "OMS/WEDC — Note technique n° 9 pour les urgences (2013) : quelle quantité d'eau est nécessaire"
  - "Suisse, Office fédéral pour l'approvisionnement économique du pays (OFAE) — Notvorrat : 9 L par personne (3 L/jour pour boire et cuisiner)"
  - AAHA — Fluid Therapy Guidelines for Dogs and Cats (2024) et Merck Veterinary Manual — Maintenance Fluid Plan (eau des animaux de compagnie)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**4 litres par personne et par jour** (boire et un peu d'hygiène)"
  - "**Minimum 3 jours** ; si vous avez la place, davantage"
  - "Exemple : 4 personnes × 3 jours = **48 L**"
  - "Plus s'il fait chaud (**peut doubler**), enfants, allaitement ou malades"
  - "Ajoutez de l'eau pour les animaux de compagnie"
  - "**Ne rationnez pas** l'eau de boisson : buvez ce dont vous avez besoin et cherchez-en d'autre"
---

# 💧 Quelle quantité d'eau stocker

## Règle rapide

**4 litres par personne et par jour**, pour boire et un minimum d'hygiène
(1 gallon ≈ 3,8 L, chiffre de Ready.gov, arrondi).

**Minimum 3 jours (72 heures)**, comme le recommande l'UE. Si vous avez la place, davantage. <!-- picto: none -->

### Pourquoi 4 litres et pas moins ?

| Chiffre | De qui | Ce que cela couvre |
|---|---|---|
| **2,5–3 L** | OMS et Manuel Sphère | Seulement boire et manger, pour **survivre** (climat tempéré, au repos) |
| 2–3 L | Certains pays européens (p. ex. Suisse : 3 L) | Boire et cuisiner, **sans** hygiène |
| **~4 L** | Ready.gov (FEMA, États-Unis) | Boire + **hygiène de base** |
| 15 L | Manuel Sphère | Minimum humanitaire avec hygiène et cuisine, si un approvisionnement arrive |

Nous retenons **4 L** : cela laisse de la marge pour la chaleur, l'effort et le lavage des mains. <!-- picto: water -->
Si vous n'avez pas la place pour autant, stockez **au moins 3 L par personne et par jour, uniquement pour boire**
et cherchez comment [rendre potable](potabilizar.md) davantage d'eau.

## Calculateur

```calculator
id: agua-litros
inputs:
  - key: personas
    label: Personnes
    default: 1
    min: 1
  - key: mascotas
    label: Animaux de compagnie
    default: 0
    min: 0
  - key: litros_mascota
    label: Litres par animal et par jour
    default: 1
    min: 0
    step: 0.5
    hint: "Chien de 20 kg ≈ 1 L. Demandez à votre vétérinaire."
  - key: dias
    label: Jours
    default: 3
    min: 1
constants:
  litros_persona: 4
formula: (personas * litros_persona + mascotas * litros_mascota) * dias
output:
  key: litros
  label: Litres à stocker
  round: up
  unit: L
```

| Personnes | Jours | Litres |
|---|---|---|
| 1 | 3 | **12 L** |
| 2 | 3 | **24 L** |
| 4 | 3 | **48 L** |
| 4 | 7 | **112 L** |
| 4 + chien de taille moyenne | 3 | **51 L** |

## Prévoyez plus si…

- Il fait très chaud : **le besoin peut doubler**. <!-- picto: hot -->
- Il y a des enfants, des mères qui allaitent ou des personnes malades.

## Comment la stocker

1. De préférence de l'**eau en bouteille** du commerce, non ouverte.
2. Si vous remplissez vous-même les récipients : alimentaires, propres, bien fermés. <!-- picto: none -->
3. Endroit **frais, sombre**, loin des carburants et des produits chimiques.
4. Eau conditionnée par vous : **renouvelez-la tous les 6 mois**. L'eau du commerce, selon sa date.
5. Notez la date sur chaque récipient.

<!-- Vérifié le 17 nov 2026 : Ready.gov (Water) dit "Never ration drinking water unless ordered to do so by authorities". Animaux de compagnie : AAHA 2024 (entretien 60 ml/kg/jour chien, 40 chat) et Merck Veterinary Manual (30 × kg + 70 ml/jour) : chien de 20 kg ≈ 0,7–1,2 L. -->

## ⚠️ À ne pas faire

- N'utilisez pas de récipients ayant contenu de l'eau de Javel, des produits chimiques ou du carburant.
- Ne comptez pas sur le robinet : lors d'une coupure, l'eau peut arriver contaminée ou ne pas arriver.
- Ne rationnez pas l'eau de boisson (sauf indication contraire des autorités) : buvez
  ce dont vous avez besoin aujourd'hui et cherchez-en d'autre pour demain.

➕ Plus d'infos dans Packs : *Appropedia*.
