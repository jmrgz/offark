---
id: emergencia-sin-pagos-con-tarjeta
category: emergencia
type: guide
priority: P1
read_time: 3
title: Sans cartes, banque ni paiements mobiles
tags: [banque, banque en ligne, carte, paiement mobile, distributeur, terminal de paiement, espèces, paiements, panne bancaire, argent]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - Commission européenne — Stratégie de l'Union de la préparation, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — fraudes par SMS et appels
card:
  - "Payez en **espèces** ; distributeurs et terminaux de paiement peuvent tomber en panne en même temps"
  - "D'abord **eau, nourriture, médicaments** et ce qui ne peut pas attendre"
  - "Notez sur papier **ce que vous payez et ce que vous devez**"
  - "Votre banque ne vous demande **jamais** vos mots de passe ni votre PIN par SMS ou appel"
  - "Répartissez vos espèces et **ne les montrez pas**"
  - "Quand ça revient : **vérifiez vos opérations**"
---

# 💳 Sans cartes, banque ni paiements mobiles

```decision
start: q1
nodes:
  q1: { ask: "Les paiements ont-ils déjà cessé de fonctionner ?", yes: now, no: soon }
  now:  { result: "Suivez les étapes ci-dessous." }
  soon: { result: "On vous a prévenu : préparez-vous avant.", guide: aviso-caida-de-pagos }
```

## Maintenant

1. Payez en **espèces**. Sans électricité ou sans réseau, les terminaux de paiement, <!-- picto: money -->
   les distributeurs, la banque en ligne et les paiements par mobile peuvent tomber en panne en même temps.
2. Dépensez d'abord pour ce qui **ne peut pas attendre** : eau, nourriture, médicaments et, <!-- picto: none -->
   si vous en avez besoin, carburant.
3. Utilisez des **petites coupures et des pièces** : il se peut que personne n'ait de monnaie. <!-- picto: none -->
4. Si un commerce vous laisse payer plus tard, **notez-le** tous les deux sur papier : <!-- picto: none -->
   quoi, combien et la date.

## Si un distributeur marche

- Retirez juste ce qu'il faut pour quelques jours et **ne faites pas la queue la nuit** ni seul.
- Cachez le clavier en tapant votre PIN.
- Si le distributeur garde votre carte ou ne donne pas l'argent, **notez** l'heure, le lieu <!-- picto: none -->
  et le montant pour réclamer plus tard.

## Factures et paiements en attente

- Les prélèvements automatiques passent en général **quand le système revient** : <!-- picto: none -->
  ne les payez pas deux fois par un autre moyen.
- Gardez tickets et justificatifs : ils vous serviront en cas de double débit.

## Protéger votre argent

- **Répartissez** votre argent liquide entre portefeuille, poche et maison.
- Ne les montrez pas et ne dites pas combien vous avez.
- Sans argent, échangez ou partagez : [troc et espèces](../comunidad/trueque-y-efectivo.md).

## Quand ça revient

1. Vérifiez **les opérations** de vos comptes et de vos cartes.
2. Si vous voyez un débit que vous ne reconnaissez pas, appelez la banque au numéro **de votre
   carte ou de son site**, jamais à celui reçu dans un message.

## ⚠️ À ne pas faire

- Donner mots de passe, PIN ou codes par SMS, appel ou e-mail, même si on dit être votre <!-- picto: none -->
  banque « pour rétablir le service » : c'est une arnaque. Plus dans
  [arnaques après les catastrophes](../seguridad/estafas-tras-desastres.md).
- Porter toutes vos espèces ensemble ou garder le PIN avec la carte.
