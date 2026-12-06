---
id: mi_plan-puntos-encuentro
category: mi_plan
type: template
priority: P0
read_time: 4
title: Points de rendez-vous
tags: [point de rendez-vous, se retrouver, évacuation, famille, carte, modifiable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consulté en 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (consulté en 2026)
---

# 📍 Points de rendez-vous

Si vous êtes séparés et qu'il n'y a pas de couverture, **tout le monde saura où aller**. Ils sont <!-- picto: none -->
enregistrés **chiffrés sur ce téléphone**. Pour garder le point exact, écrivez ses
**coordonnées** dans *Emplacement* (copiez-les depuis le GPS) : il apparaît aussi sur la
carte d'OffArk.

| Point | Pour quand | Comment le choisir |
|---|---|---|
| **Près de la maison** | Incendie ou évacuation de l'immeuble | À quelques mètres, facile à voir, hors de portée de la fumée |
| **Hors du quartier** | Impossible de rentrer à la maison | Lieu connu de tous et accessible à pied |
| **Hors de la ville** | Évacuation de la zone | Maison de la famille ou d'amis, dans une autre direction que le risque principal |

- Évitez les **zones inondables**, les lits de rivière, les sous-sols et le pied des **immeubles
  hauts** ou des façades qui peuvent tomber.
- Convenez de **combien de temps attendre** et de quoi faire si quelqu'un n'arrive pas
  (laisser un mot, prévenir le contact hors de la zone).
- **Allez-y à pied au moins une fois** avec les enfants pour qu'ils connaissent le chemin.
  Vous pouvez [enregistrer l'itinéraire sur la carte](../usar_offark/mapas-sin-conexion.md).

🧰 [Voir mes coordonnées (GPS)](tool:gps) · [Ouvrir la carte](tool:mapa) <!-- picto: map -->

```form
sections:
  - title: "Points de rendez-vous"
    repeat: true
    fields:
      - { key: name, label: "Nom du point", type: text, hint: "Près de la maison, hors du quartier, hors de la ville…" }
      - { key: when, label: "Quand l'utiliser", type: text }
      - { key: place, label: "Description du lieu", type: textarea, hint: "Ce que l'on voit, où attendre exactement" }
      - { key: location, label: "Emplacement", type: location }
      - { key: route, label: "Comment y aller (à pied)", type: textarea }
      - { key: wait_time, label: "Combien de temps attendre", type: text }
      - { key: if_missing, label: "Si quelqu'un n'arrive pas", type: textarea, hint: "Où laisser un mot, qui prévenir" }
      - { key: practiced, label: "Nous avons fait le trajet ensemble", type: checkbox }
```

## ⚠️ À ne pas faire

- Ne choisissez pas un lieu que seule une personne de la maison connaît.
- Ne retournez pas dans un bâtiment en flammes ou endommagé pour chercher quelqu'un :
  prévenez les pompiers ou les services d'urgence s'ils sont disponibles.
