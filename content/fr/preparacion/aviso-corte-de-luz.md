---
id: preparacion-aviso-corte-de-luz
category: preparacion
type: checklist
priority: P0
read_time: 3
title: Avant une coupure de courant
tags: [avis de coupure, coupure programmée, coupure de courant, électricité, se préparer, recharger, réfrigérateur]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages
  - CDC — Food Safety During a Power Outage
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130
card:
  - "**Rechargez** téléphones, batteries externes et lampes torches"
  - "**Stockez de l'eau** : sans courant, la pompe de l'immeuble peut s'arrêter"
  - "Congelez des bouteilles et **réglez le réfrigérateur plus froid**"
  - "Retirez des **espèces** et faites le plein"
  - "Appareils médicaux ou médicaments au froid : **plan de secours**"
  - "Téléchargez dans OffArk **votre zone de la carte**"
---

# ⚡ Avant une coupure de courant

```decision
start: q1
nodes:
  q1: { ask: "Le courant est-il déjà coupé ?", yes: now, no: soon }
  now:  { result: "Allez à l'urgent : que faire en cas de coupure de courant.", guide: apagon }
  soon: { result: "Suivez la liste ci-dessous et cochez ce que vous faites." }
```

On vous a prévenu d'une coupure (programmée, pour des travaux, à cause d'un orage…). <!-- picto: none -->
Cochez au fur et à mesure : c'est enregistré dans le téléphone.

## Est-ce un vrai avis ?

- Les fournisseurs préviennent par courrier, par une affiche dans le hall ou sur leur site. <!-- picto: none -->
  Vérifiez-le **sur leur site ou à leur numéro officiel**, pas avec le lien ou le
  numéro du message.
- Aucun vrai fournisseur ne vous demande de payer ni de donner vos données pour éviter une coupure.

## Énergie et lumière

- [ ] Rechargez **téléphones, batteries externes** et tout appareil sur batterie
- [ ] Lampes torches ou lampes **à piles**, une par personne, et des piles de rechange
- [ ] Radio à piles ou à dynamo, et sachez où elle est
- [ ] Si vous avez un groupe électrogène : **seulement dehors**, avec le carburant rangé loin de l'habitation <!-- picto: none -->

## Eau

- [ ] Remplissez bouteilles et casseroles : dans les immeubles avec **pompe**, sans courant, l'eau est coupée dans les étages élevés
- [ ] Remplissez la baignoire ou des seaux pour les toilettes et le nettoyage

## Nourriture et froid

- [ ] Réglez le réfrigérateur et le congélateur **au plus froid** quelques heures avant
- [ ] Congelez des bouteilles d'eau : elles gardent le froid et se boivent ensuite
- [ ] Ayez de la nourriture qui se mange **sans cuisson** pour la durée de la coupure
- [ ] Si vous cuisinez au feu ou au réchaud de camping : **seulement dehors**

## Santé

- [ ] Appareils médicaux électriques (oxygène, respirateur…) : batteries chargées et un endroit avec du courant où aller <!-- picto: doctor -->
- [ ] Médicaments qui vont au réfrigérateur : glacière et pains de glace
- [ ] Prévenez les voisins âgés ou qui vivent seuls <!-- picto: elderly -->

## Argent, voiture et maison

- [ ] Retirez des **espèces** en petites coupures : terminaux de paiement et distributeurs peuvent tomber en panne
- [ ] Faites le **plein** de la voiture : les stations-service ont besoin de courant
- [ ] Apprenez à ouvrir **à la main** la porte de garage, le volet ou le portail électriques <!-- picto: none -->
- [ ] Ordinateur et télé : enregistrez votre travail et **débranchez** avant la coupure

## Sur le téléphone

- [ ] Téléchargez dans OffArk **votre zone de la carte** : [cartes hors connexion](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Notez sur papier les numéros de téléphone importants : [contacts d'urgence](../mi_plan/contactos-emergencia.md)

## ⚠️ À ne pas faire

- Prendre l'ascenseur peu avant l'heure de la coupure.
- Allumer un groupe électrogène, un barbecue ou un brasero **à l'intérieur** de la maison ou du garage.

Quand la coupure arrive : [que faire en cas de coupure de courant](../emergencia/apagon.md).
