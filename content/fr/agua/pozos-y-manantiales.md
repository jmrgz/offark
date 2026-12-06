---
id: agua-pozos-y-manantiales
category: agua
type: guide
priority: P1
read_time: 4
title: "Puits et sources : protéger et désinfecter"
tags: [eau, puits, source, fontaine, désinfecter un puits, inondation, chloration, calculateur]
review: cross-checked
sources:
  - CDC — How to Disinfect Wells After an Emergency (consulté en 2026)
  - "OMS — Guidelines for drinking-water quality, 4e éd. avec addenda (2022) : inspection sanitaire des puits et sources"
  - "Projet Sphère — Manuel Sphère (2018), Approvisionnement en eau et assainissement : distances aux latrines"
  - EPA — What to Do After the Flood, private wells (consulté en 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Latrines, ordures et animaux à **30 m ou plus**, et **en contrebas**"
  - "Puits : **margelle haute, couvercle** et sol qui évacue l'eau vers l'extérieur"
  - "Un seau et une corde **réservés au puits**, sans toucher le sol"
  - "Même si elle semble propre : **rendez potable** l'eau de boisson"
  - "Après une inondation : **chlorez le puits** (1 L d'eau de Javel 5 % pour 500 L) et attendez 12 h"
  - "**Ne descendez jamais** dans un puits : gaz et éboulements tuent"
---

# 💧 Puits et sources : protéger et désinfecter

Un puits ou une source peut fournir de l'eau pendant des **mois**. Ce qui les <!-- picto: water -->
salit le plus, ce sont les excréments (humains et animaux) amenés par la pluie. Protégez-les
et **traitez toujours l'eau de boisson** : [Rendre l'eau potable](potabilizar.md).

## 1. Protégez le point d'eau

| Quoi | Comment |
|---|---|
| **Distance** | Latrines, fosses, ordures, fumier et enclos à **30 m ou plus**, et toujours **plus bas** que le point d'eau |
| **Animaux** | Clôturez avec un grillage ou des branches sur quelques mètres autour ; faites-les boire à un abreuvoir à part |
| **Margelle** (puits) | Muret d'au moins **50 cm** au-dessus du sol et **couvercle** qui ferme |
| **Sol autour** | Dalle, pierres ou argile tassée en pente **vers l'extérieur** et une rigole qui éloigne l'eau renversée |
| **Seau et corde** | Réservés au puits ; suspendez-les pour qu'ils **ne touchent pas le sol**. Mieux encore, une pompe à main |
| **Source** | Prenez l'eau **là où elle jaillit**, avec un tuyau ou une goulotte propre. Ni latrines ni bétail sur la pente **au-dessus** |

## 2. Usage quotidien

1. Lavez-vous les mains avant de puiser. <!-- picto: wash -->
2. Utilisez des récipients propres et fermés pour la transporter. <!-- picto: none -->
3. **Ne lavez ni linge, ni vous-même, ni animaux** près du point d'eau : faites-le à <!-- picto: none -->
   30 m ou plus, avec l'eau déjà puisée.
4. Regardez l'eau chaque jour : si sa **couleur, son odeur ou son goût** change, considérez-la comme suspecte. <!-- picto: water -->

## 3. Méfiez-vous si…

- Le puits ou la source a été **inondé** ou a reçu de l'eau de ruissellement. <!-- picto: flood -->
- Il y a des **animaux morts**, des excréments ou des ordures à côté ou dedans. <!-- picto: none -->
- Plusieurs personnes qui en boivent ont la **diarrhée**. <!-- picto: diarrhoea -->

Alors : ne buvez pas sans faire bouillir ou chlorer, et désinfectez le puits (étape 4). <!-- picto: none -->

## 4. Désinfecter un puits (après inondation ou contamination)

```calculator
id: pozo-lejia-litros
inputs:
  - key: d
    label: Diamètre du puits (m)
    default: 1
    min: 0.05
    step: 0.05
  - key: h
    label: Hauteur d'eau dans le puits (m)
    default: 3
    min: 0.1
    step: 0.1
    hint: "De la surface de l'eau jusqu'au fond."
formula: d * d * h * 1.57
output:
  key: litros
  label: "Eau de Javel 5–6 % sans parfum"
  unit: L
  decimals: 1
```

Cela équivaut à **1 L d'eau de Javel pour 500 L d'eau** du puits. <!-- picto: none -->

1. **Coupez le courant** de la pompe s'il y en a une. <!-- picto: none -->
2. Tirez de l'eau (avec la pompe ou au seau) jusqu'à ce qu'elle sorte **claire**. <!-- picto: none -->
3. Mélangez l'eau de Javel dans un seau avec **10–20 L d'eau** et versez-la dans le puits, <!-- picto: none -->
   loin des câbles.
4. **Brassez** : reversez de l'eau dans le puits au seau (ou avec un tuyau depuis un robinet) <!-- picto: none -->
   et mouillez bien les **parois** du puits pendant 5–10 minutes.
5. Si le puits alimente la maison, ouvrez chaque robinet jusqu'à ce que **ça sente le chlore**, puis fermez-le. <!-- picto: none -->
6. Attendez **au moins 12 heures** sans utiliser l'eau. <!-- picto: time -->
7. Videz l'eau chlorée sur de la **terre sans plantes**, loin des rivières, <!-- picto: none -->
   des étangs et de la fosse septique, jusqu'à ce qu'elle **ne sente plus** le chlore.
8. Continuez à **faire bouillir ou chlorer** l'eau de boisson. S'il y a un laboratoire, faites une <!-- picto: water -->
   analyse au bout de **7–10 jours**.

## ⚠️ À ne pas faire

- **Ne descendez jamais** dans un puits ni dans un local de pompe fermé : il peut y avoir <!-- picto: danger -->
  des gaz sans odeur qui font perdre connaissance en quelques secondes, et les parois s'effondrent.
- Ne vous fiez pas au fait que l'eau du puits « a toujours été bonne » : après une <!-- picto: none -->
  inondation, elle ne l'est plus.
- Si l'eau peut contenir de l'**essence, du gazole ou des produits chimiques** (odeur, reflets), ni <!-- picto: none -->
  l'ébullition ni le chlore ne la rendent buvable : ne la buvez pas.
- Ne creusez pas de latrines et n'enterrez ni ordures ni animaux en amont du point d'eau.

Plus : [Trouver de l'eau](encontrar-agua.md) · [Latrine à fosse et en tranchée](../higiene/letrina-de-pozo.md).

➕ Plus d'infos dans Packs : *Appropedia*.
