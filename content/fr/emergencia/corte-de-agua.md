---
id: emergencia-corte-de-agua
category: emergencia
type: guide
priority: P0
read_time: 2
title: Coupure d'eau
tags: [eau, coupure, sans eau, réserve, avis d'ébullition, sécheresse]
review: cross-checked
sources:
  - CDC — Make Water Safe During an Emergency (2026)
  - CDC — How to Find Clean Water in an Emergency (2026)
  - "OMS — Hand Hygiene: Why, How & When (2009)"
  - "Croix-Rouge américaine — Flood Safety : remplir la baignoire et les éviers ; cette eau, seulement pour les toilettes et le nettoyage (consulté 2026)"
  - "Gouvernement de l'Alberta — Water shortages : seau d'eau non potable pour les toilettes (consulté 2026)"
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**Remplissez** bouteilles, casseroles et baignoire dès l'annonce"
  - "Si l'eau du robinet **n'est pas sûre** : ni boire, cuisiner, dents, glaçons ni biberons"
  - "Répartissez : **boire d'abord**, puis cuisiner, puis hygiène"
  - "Eau cachée : **chauffe-eau**, réservoir des toilettes (pas la cuvette), glaçons, conserves"
  - "Dans le doute, **rendez-la potable**"
  - "**Jamais** : radiateurs, piscine ou eau avec carburant ou produits chimiques"
---

# 🚱 Coupure d'eau

```decision
start: q1
nodes:
  q1: { ask: "L'eau est-elle déjà coupée ?", yes: now, no: soon }
  now:  { result: "Suivez les étapes ci-dessous." }
  soon: { result: "On vous a prévenu d'une coupure : préparez-vous avant.", guide: aviso-corte-de-agua }
```

## Maintenant

1. **Remplissez** bouteilles, casseroles et la baignoire **dès** l'annonce de la coupure <!-- picto: water -->
   (l'eau de la baignoire, seulement pour le nettoyage et les toilettes).
2. Si on dit que l'eau du robinet **n'est pas sûre** : ne l'utilisez pas pour boire, <!-- picto: danger -->
   cuisiner, vous brosser les dents, la vaisselle, les mains, les glaçons ni les biberons.
3. Répartissez : **boire d'abord**, puis cuisiner, puis hygiène. <!-- picto: water -->
   Quantité nécessaire : [combien d'eau stocker](../agua/cuanta-guardar.md).

## Eau cachée dans la maison

| Utilisable | Condition |
|---|---|
| **Ballon / chauffe-eau** | Pas le circuit de chauffage |
| **Réservoir** des toilettes (pas la cuvette) | Claire et sans pastilles nettoyantes |
| **Glaçons** | Faits avec de l'eau sûre |
| Liquide des **conserves** de fruits et légumes | — |

Si vous en doutez, **rendez-la potable** : [rendre l'eau potable](../agua/potabilizar.md).

## Économiser

- Lavez-vous les mains avec peu d'eau et du savon, ou du gel hydroalcoolique si elles ne sont pas
  visiblement sales.
- Toilettes : tirez la chasse avec un seau d'eau déjà utilisée, pas à chaque fois. <!-- picto: toilet -->

## ⚠️ À ne pas faire

- Boire l'eau des **radiateurs ou chaudières** de chauffage.
- Boire l'eau de **piscine ou de spa** (elle sert seulement au nettoyage).
- Utiliser de l'eau avec du **carburant ou des produits chimiques** : ni la faire bouillir ni l'eau de Javel
  ne la rendent sûre.

➕ Plus d'infos dans Packs : *Appropedia*.
