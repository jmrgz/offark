---
id: preparacion-aviso-corte-de-agua
category: preparacion
type: checklist
priority: P0
read_time: 2
title: Avant une coupure d'eau
tags: [avis de coupure, coupure programmée, eau, robinet, remplir, se préparer, chauffe-eau]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - CDC — Creating and Storing an Emergency Water Supply
card:
  - "**Remplissez** bouteilles et casseroles pour boire et cuisiner"
  - "Baignoire ou seaux pour les **toilettes** et le nettoyage"
  - "Lessive et vaisselle **avant** la coupure"
  - "Chauffe-eau électrique : **éteignez-le** s'il risque de se vider"
  - "Au retour, laissez **couler l'eau** jusqu'à ce qu'elle soit claire"
---

# 🚰 Avant une coupure d'eau

```decision
start: q1
nodes:
  q1: { ask: "L'eau est-elle déjà coupée ?", yes: now, no: soon }
  now:  { result: "Allez à l'urgent : que faire en cas de coupure d'eau.", guide: corte-de-agua }
  soon: { result: "Suivez la liste ci-dessous et cochez ce que vous faites." }
```

On vous a prévenu d'une coupure d'eau. Cochez au fur et à mesure : c'est enregistré <!-- picto: none -->
dans le téléphone.

## Est-ce un vrai avis ?

- Vérifiez-le sur le **site ou au numéro officiel** de votre service des eaux ou <!-- picto: none -->
  de la mairie, pas avec le lien ou le numéro du message.

## Eau pour boire et cuisiner

- [ ] Remplissez des bouteilles et des casseroles propres avec couvercle : environ **4 litres par personne et par jour** de coupure
- [ ] Achetez de l'eau en bouteille si la coupure doit être longue
- [ ] De l'eau pour les animaux

Combien il en faut : [quelle quantité d'eau stocker](../agua/cuanta-guardar.md).

## Eau pour tout le reste

- [ ] Remplissez la **baignoire** ou des seaux : pour la chasse d'eau et le nettoyage
- [ ] Lavez le linge et la vaisselle et douchez-vous **avant** la coupure
- [ ] Ayez du **gel hydroalcoolique** et des lingettes pour les mains

## Maison

- [ ] Ballon ou cumulus **électrique** : éteignez-le s'il peut se retrouver à sec
- [ ] Sachez où est la **vanne d'arrêt** générale de votre logement

## Quand l'eau revient

1. Ouvrez un robinet et laissez **couler l'eau** quelques minutes, jusqu'à ce qu'elle sorte <!-- picto: none -->
   claire et sans air.
2. Si on dit qu'elle **n'est pas sûre**, ne la buvez pas sans la traiter : [rendre l'eau potable](../agua/potabilizar.md).
3. Rallumez le chauffe-eau quand il a de l'eau.

Si la coupure a déjà commencé : [que faire en cas de coupure d'eau](../emergencia/corte-de-agua.md).
