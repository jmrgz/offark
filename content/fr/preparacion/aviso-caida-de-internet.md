---
id: preparacion-aviso-caida-de-internet
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Avant une panne d'internet ou du téléphone
tags: [avis, panne du réseau, sans internet, sans réseau, téléphone, se préparer, cartes hors connexion, communications]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Make a Plan
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130
card:
  - "Téléchargez dans OffArk **votre zone de la carte** et ce que vous voulez lire"
  - "Numéros importants **sur papier**"
  - "Convenez d'un **point et d'une heure de rendez-vous**"
  - "Gardez sous la main une **radio** à piles"
  - "Retirez des **espèces** : cartes et paiement mobile ont besoin du réseau"
  - "Rechargez téléphones et **batteries externes**"
---

# 📶 Avant une panne d'internet ou du téléphone

```decision
start: q1
nodes:
  q1: { ask: "N'y a-t-il déjà plus d'internet ni de réseau ?", yes: now, no: soon }
  now:  { result: "Allez à l'urgent : que faire sans internet ni téléphone.", guide: sin-internet-ni-movil }
  soon: { result: "Suivez la liste ci-dessous et cochez ce que vous faites." }
```

On vous a prévenu d'une panne du réseau (travaux, orage, coupure de courant prévue…). <!-- picto: none -->
Ce que vous n'avez pas **avant** dans le téléphone ou sur papier, vous ne pourrez pas le chercher après.

## Informations hors connexion

- [ ] Téléchargez dans OffArk **votre zone de la carte** : [cartes hors connexion](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Téléchargez les packs et les bibliothèques que vous voulez avoir sous la main
- [ ] Enregistrez dans le téléphone, ou imprimez, **ordonnances, comptes rendus médicaux et documents** importants
- [ ] Notez les adresses utiles : centre de santé, pharmacie, mairie

## Garder le contact avec vos proches

- [ ] Numéros de téléphone importants **sur papier** : [contacts d'urgence](../mi_plan/contactos-emergencia.md)
- [ ] Convenez d'un **point de rendez-vous et d'un horaire** si vous ne pouvez pas vous appeler : [points de rendez-vous](../mi_plan/puntos-encuentro.md)
- [ ] Préparez les **messages sans réseau** d'OffArk avec les téléphones de la maison : [messages sans réseau](../usar_offark/mensajes-sin-red.md)

## Batterie et radio

- [ ] Rechargez téléphones et **batteries externes**
- [ ] Radio à piles ou à dynamo avec des piles de rechange : [écouter la radio en cas d'urgence](../senales/escuchar-radio-emergencia.md)

## Argent

- [ ] Retirez des **espèces** en petites coupures : terminaux de paiement, paiement mobile et banque en ligne ont besoin du réseau
- [ ] Payez d'avance l'urgent qui ne se paie que par internet

## Travail et études

- [ ] Téléchargez ce dont vous aurez besoin et prévenez que vous pouvez être sans connexion

Quand le réseau tombe : [que faire sans internet ni téléphone](../emergencia/sin-internet-ni-movil.md).
