---
id: emergencia-sin-internet-ni-movil
category: emergencia
type: guide
priority: P0
read_time: 3
title: Sans internet ni téléphone
tags: [sans internet, sans réseau, sans téléphone, panne du réseau, antennes, wifi, données mobiles, sms, radio, communications]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Power Outages (communications)
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130
card:
  - "Voyez ce qui ne marche pas : **wifi, données ou appels** ; chacun a sa solution"
  - "Des **SMS** plutôt que des appels : ils passent avec moins de réseau"
  - "Économisez la batterie : **mode avion** s'il n'y a aucun réseau"
  - "Informez-vous par la **radio** à piles ou de la voiture"
  - "Respectez le **point et l'heure de rendez-vous** du plan familial"
  - "Cartes et distributeurs peuvent tomber en panne : utilisez des **espèces**"
---

# 📵 Sans internet ni téléphone

```decision
start: q1
nodes:
  q1: { ask: "Le réseau est-il déjà tombé ?", yes: now, no: soon }
  now:  { result: "Suivez les étapes ci-dessous." }
  soon: { result: "On vous a prévenu : préparez-vous avant que le réseau tombe.", guide: aviso-caida-de-internet }
```

## Maintenant

1. Voyez **ce qui ne marche pas** : plus de wifi, plus de données ou plus d'appels du tout ? <!-- picto: none -->
   Si seul le wifi de la maison est coupé, les données mobiles peuvent encore marcher.
2. En cas de **coupure de courant**, la box ne marche pas : utilisez les données mobiles. <!-- picto: none -->
   Les antennes tiennent quelques heures sur batteries, puis peuvent tomber.
3. Pour prévenir vos proches, de **courts SMS** valent mieux que des appels : ils passent <!-- picto: none -->
   avec moins de réseau et arrivent quand il revient un instant.
4. Les **appels d'urgence** peuvent passer même si votre opérateur n'a pas <!-- picto: none -->
   de réseau, s'il y a une antenne à proximité.

## Batterie

- Sans aucun réseau, le téléphone s'use beaucoup à le chercher : mettez le **mode avion** <!-- picto: none -->
  et enlevez-le de temps en temps pour voir s'il revient.
- Baissez la luminosité et fermez ce que vous n'utilisez pas : [économiser la batterie du téléphone](../fuego_energia/ahorrar-bateria.md).

## S'informer

- **Radio FM ou AM** à piles, à dynamo ou celle de la voiture : [écouter la radio en cas d'urgence](../senales/escuchar-radio-emergencia.md).
- Demandez aux voisins et à la mairie, aux centres de santé ou aux pompiers.
- **Ne diffusez pas de rumeurs** : ne transmettez que ce qui vient d'une source officielle.

## Se retrouver sans téléphone

1. Si vous avez un **point de rendez-vous et un horaire**, respectez-les : [points de rendez-vous](../mi_plan/puntos-encuentro.md).
2. Si vous quittez la maison, laissez un **mot sur la porte** ou à l'intérieur : où vous allez et <!-- picto: none -->
   à quelle heure vous rentrez.
3. Les numéros de téléphone de votre famille, **notés sur papier** : [contacts d'urgence](../mi_plan/contactos-emergencia.md).

## Ce qui marche encore dans OffArk

- Les guides, la carte avec vos zones et les outils : ils n'ont pas besoin d'internet. <!-- picto: map -->
- **Messages sans réseau** avec les téléphones proches : [messages sans réseau](../usar_offark/mensajes-sin-red.md).

## Si ça dure des jours

- Cartes, paiement mobile et distributeurs peuvent tomber en panne sans réseau : [sans cartes ni paiements mobiles](sin-pagos-con-tarjeta.md). <!-- picto: none -->
- Organisez-vous entre voisins : qui a une radio, qui va chercher les nouvelles et quand.

## ⚠️ À ne pas faire

- Appeler encore et encore : ça sature le peu de réseau qui reste et vide la batterie.
- Croire les messages qui demandent des données ou de l'argent « pour rétablir la ligne » : <!-- picto: none -->
  [arnaques après les catastrophes](../seguridad/estafas-tras-desastres.md).
