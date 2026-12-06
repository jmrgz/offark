---
id: preparacion-aviso-caida-de-pagos
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Avant une panne des paiements
tags: [avis, banque, banque en ligne, carte, paiement mobile, distributeur, espèces, paiements, se préparer, argent]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — fraudes par SMS et appels
card:
  - "Des **espèces** pour quelques jours de courses de base, en petites coupures"
  - "Payez l'urgent **avant** et faites le plein"
  - "Médicaments et nourriture pour **quelques jours**"
  - "Sur papier : le numéro d'**opposition des cartes** de la banque"
  - "Un avis qui demande des mots de passe ou de l'argent est **une arnaque**"
---

# 🏦 Avant une panne des paiements

```decision
start: q1
nodes:
  q1: { ask: "Les paiements ont-ils déjà cessé de fonctionner ?", yes: now, no: soon }
  now:  { result: "Allez à l'urgent : que faire sans cartes ni paiements mobiles.", guide: sin-pagos-con-tarjeta }
  soon: { result: "Suivez la liste ci-dessous et cochez ce que vous faites." }
```

On vous a prévenu que cartes, banque en ligne ou paiements par mobile peuvent <!-- picto: none -->
tomber en panne (maintenance de la banque, coupure de courant prévue, panne du réseau…).

## Est-ce un vrai avis ?

- Vérifiez-le dans **l'appli ou sur le site de votre banque**, en vous connectant vous-même, pas depuis le <!-- picto: none -->
  lien du message.
- Un avis qui vous demande **vos mots de passe, votre PIN, un code ou de virer votre argent** sur <!-- picto: none -->
  un autre compte est une arnaque : [arnaques après les catastrophes](../seguridad/estafas-tras-desastres.md).

## Espèces

- [ ] Retirez de l'**argent liquide** pour quelques jours de courses de base
- [ ] En **petites coupures et en pièces**
- [ ] Répartissez-le : une partie chez vous et une autre dans le sac d'évacuation

Plus sur l'argent liquide et le troc : [troc et espèces](../comunidad/trueque-y-efectivo.md).

## Payer avant

- [ ] Achetez les **médicaments** et la nourriture de base pour quelques jours
- [ ] Faites le **plein** de la voiture
- [ ] Payez d'avance l'urgent qui ne se paie que par carte ou par internet

## Données sur papier

- [ ] Numéro de téléphone d'**opposition des cartes** de votre banque (au dos de la carte ou sur son site)
- [ ] Téléphone et adresse de votre **agence**
- [ ] Jamais le PIN ni les mots de passe sur le même papier ni avec la carte

Quand les paiements tombent en panne : [que faire sans cartes ni paiements mobiles](../emergencia/sin-pagos-con-tarjeta.md).
