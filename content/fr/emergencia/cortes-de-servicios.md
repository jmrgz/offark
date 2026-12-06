---
id: emergencia-cortes-de-servicios
category: emergencia
type: decision
priority: P0
read_time: 1
title: Sans électricité, eau, internet ou paiements
tags: [coupure, coupure de courant, sans électricité, sans eau, sans internet, sans réseau, sans téléphone, banque, carte, paiement mobile, distributeur, avis de coupure]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages, Water, Financial Preparedness
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130
---

# 🔌 Sans électricité, eau, internet ou paiements

Répondez et je vous emmène aux étapes de votre cas : **si c'est déjà
arrivé** ou **si on vous a prévenu** que ça va arriver.

```decision
start: q1
nodes:
  q1: { ask: "La coupure a-t-elle déjà commencé ?", yes: n1, no: s1 }
  n1: { ask: "Le courant est-il coupé ?", yes: now_power, no: n2 }
  n2: { ask: "L'eau du robinet manque-t-elle ou n'est-elle pas sûre ?", yes: now_water, no: n3 }
  n3: { ask: "Sans internet ou sans réseau sur le téléphone ?", yes: now_net, no: now_pay }
  s1: { ask: "Vous a-t-on prévenu d'une coupure de courant ?", yes: soon_power, no: s2 }
  s2: { ask: "D'une coupure d'eau ?", yes: soon_water, no: s3 }
  s3: { ask: "D'une panne d'internet ou du réseau mobile ?", yes: soon_net, no: soon_pay }
  now_power:  { result: "Coupure de courant : que faire maintenant.", guide: apagon }
  now_water:  { result: "Coupure d'eau : que faire maintenant.", guide: corte-de-agua }
  now_net:    { result: "Sans internet ni téléphone : que faire maintenant.", guide: sin-internet-ni-movil }
  now_pay:    { result: "Sans cartes, banque ni paiements mobiles : que faire maintenant.", guide: sin-pagos-con-tarjeta }
  soon_power: { result: "Avant une coupure de courant : préparez-vous.", guide: aviso-corte-de-luz }
  soon_water: { result: "Avant une coupure d'eau : préparez-vous.", guide: aviso-corte-de-agua }
  soon_net:   { result: "Avant une panne d'internet ou du téléphone : préparez-vous.", guide: aviso-caida-de-internet }
  soon_pay:   { result: "Avant une panne des paiements : préparez-vous.", guide: aviso-caida-de-pagos }
```

## C'est déjà arrivé

- [Coupure de courant](apagon.md) <!-- picto: none -->
- [Coupure d'eau](corte-de-agua.md) <!-- picto: none -->
- [Sans internet ni téléphone](sin-internet-ni-movil.md) <!-- picto: none -->
- [Sans cartes, banque ni paiements mobiles](sin-pagos-con-tarjeta.md) <!-- picto: none -->

## On vous a prévenu

- [Avant une coupure de courant](../preparacion/aviso-corte-de-luz.md) <!-- picto: none -->
- [Avant une coupure d'eau](../preparacion/aviso-corte-de-agua.md) <!-- picto: none -->
- [Avant une panne d'internet ou du téléphone](../preparacion/aviso-caida-de-internet.md) <!-- picto: none -->
- [Avant une panne des paiements](../preparacion/aviso-caida-de-pagos.md) <!-- picto: none -->

Une coupure en entraîne souvent une autre : **sans électricité**, en quelques heures <!-- picto: none -->
peuvent tomber en panne l'eau des immeubles avec pompe, les antennes mobiles, les
distributeurs et les terminaux de paiement. Consultez aussi ces guides.
