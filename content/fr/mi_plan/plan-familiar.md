---
id: mi_plan-plan-familiar
category: mi_plan
type: template
priority: P0
read_time: 10
title: Plan familial d'urgence
tags: [plan, famille, point de rendez-vous, contact, communication, modifiable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consulté en 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (consulté en 2026)
---

# 📋 Plan familial d'urgence

Remplissez-le **avec tous ceux de la maison**, au calme. Ce que vous écrivez est enregistré <!-- picto: none -->
**chiffré sur ce téléphone** et n'en sort pas, sauf si vous l'exportez.

- **Faites aussi une copie sur papier** pour chaque sac et chaque portefeuille : le téléphone <!-- picto: none -->
  peut tomber à court de batterie.
- Choisissez **deux points de rendez-vous** (près de la maison et hors du quartier) et un <!-- picto: map -->
  **hors de la ville**, loin des zones inondables ou des immeubles hauts.
- Choisissez un **contact hors de la zone** : il est souvent plus facile d'appeler loin que <!-- picto: phone -->
  dans la zone touchée. Tous le préviennent de l'endroit où ils sont.
- **D'abord des messages courts (SMS)** : ils passent quand les appels ne passent pas.
  Exemple : *« Je vais bien. À [lieu]. »*
- **Sans aucune couverture** : ajoutez-vous dès maintenant comme contacts dans OffArk pour
  vous passer des messages par QR ([Messages sans réseau](../usar_offark/mensajes-sin-red.md)).
- **Entraînez-vous** (aller à pied au point de rendez-vous, tester les talkies-walkies) et
  **révisez-le une fois par an**.

Plus de détails dans *Contacts d'urgence*, *Santé de la famille* et <!-- picto: none -->
*Points de rendez-vous*.

```form
sections:
  - title: "Personnes de la maison"
    repeat: true
    fields:
      - { key: name, label: "Nom", type: text }
      - { key: phone, label: "Téléphone", type: phone }
      - { key: birth_date, label: "Date de naissance", type: date }
      - { key: health, label: "Maladies ou besoins (mobilité, audition…)", type: textarea }
      - { key: meds, label: "Médicaments et doses (tels que prescrits par son médecin)", type: textarea }
      - { key: allergies, label: "Allergies", type: textarea }
      - { key: place_name, label: "École ou travail", type: text }
      - { key: place_address, label: "Adresse de l'école ou du travail", type: text }
      - { key: place_phone, label: "Téléphone de l'école ou du travail", type: phone }
      - { key: pickup, label: "Qui vient le chercher s'il ne peut pas rentrer", type: text }
  - title: "Points de rendez-vous"
    fields:
      - { key: meet_near, label: "Près de la maison (incendie, évacuation de l'immeuble)", type: text, hint: "Porche d'en face, lampadaire du coin…" }
      - { key: meet_near_loc, label: "Emplacement près de la maison", type: location }
      - { key: meet_far, label: "Hors du quartier (impossible de rentrer à la maison)", type: text, hint: "Bibliothèque, place, maison d'un proche…" }
      - { key: meet_far_loc, label: "Emplacement hors du quartier", type: location }
      - { key: meet_out, label: "Hors de la ville (évacuation de la zone)", type: text }
      - { key: meet_out_loc, label: "Emplacement hors de la ville", type: location }
  - title: "Contact hors de la zone"
    fields:
      - { key: ooa_name, label: "Nom", type: text }
      - { key: ooa_phone, label: "Téléphone", type: phone }
      - { key: ooa_phone2, label: "Autre téléphone", type: phone }
      - { key: ooa_notes, label: "Notes (e-mail, autre moyen de contact)", type: textarea }
  - title: "Comment nous communiquons"
    fields:
      - { key: who_alerts, label: "Qui prévient tout le monde du point de rendez-vous", type: text }
      - { key: emergency_number, label: "Numéro d'urgence local", type: phone, hint: "Celui de votre pays" }
      - { key: walkie_main, label: "Talkie-walkie : canal principal et sous-code", type: text }
      - { key: walkie_backup, label: "Talkie-walkie : canal de secours", type: text }
      - { key: listen_times, label: "Heures d'écoute", type: text, hint: "Par exemple, chaque heure pile pendant 5 minutes" }
      - { key: alerts_how, label: "Comment nous recevons les alertes officielles", type: text, hint: "Station de radio, appli, SMS…" }
  - title: "Maison"
    fields:
      - { key: water_shutoff, label: "Robinet d'arrêt de l'eau", type: text }
      - { key: power_panel, label: "Tableau électrique", type: text }
      - { key: gas_shutoff, label: "Robinet du gaz", type: text }
      - { key: extinguisher, label: "Extincteur", type: text }
      - { key: go_bags, label: "Sacs de départ", type: text }
      - { key: supplies, label: "Réserve d'eau et de nourriture", type: text }
      - { key: docs_copies, label: "Copie des documents", type: text }
      - { key: spare_keys, label: "Clés de rechange (qui les a)", type: text }
  - title: "Animaux de compagnie"
    repeat: true
    fields:
      - { key: pet_name, label: "Nom et espèce", type: text }
      - { key: pet_chip, label: "Numéro de puce électronique", type: text }
      - { key: pet_vet, label: "Vétérinaire", type: text }
      - { key: pet_vet_phone, label: "Téléphone du vétérinaire", type: phone }
      - { key: pet_carer, label: "Qui s'en occupe", type: text }
      - { key: pet_shelter, label: "Hébergement qui accepte les animaux", type: text }
  - title: "Assurances"
    repeat: true
    fields:
      - { key: ins_type, label: "Type (habitation, voiture, santé, vie…)", type: text }
      - { key: ins_company, label: "Compagnie", type: text }
      - { key: ins_policy, label: "Numéro de contrat", type: text }
      - { key: ins_phone, label: "Téléphone des sinistres", type: phone }
  - title: "Évacuation"
    fields:
      - { key: route_main, label: "Itinéraire principal pour quitter la zone", type: textarea }
      - { key: route_alt, label: "Itinéraire alternatif", type: textarea }
      - { key: dest_1, label: "Destination 1 (famille, amis, hébergement)", type: text }
      - { key: dest_1_loc, label: "Emplacement de la destination 1", type: location }
      - { key: dest_1_phone, label: "Téléphone de la destination 1", type: phone }
      - { key: dest_2, label: "Destination 2", type: text }
      - { key: dest_2_loc, label: "Emplacement de la destination 2", type: location }
      - { key: dest_2_phone, label: "Téléphone de la destination 2", type: phone }
  - title: "Révision"
    fields:
      - { key: reviewed_on, label: "Dernière révision", type: date }
      - { key: practiced, label: "Nous l'avons mis en pratique cette année", type: checkbox }
```

## ⚠️ À ne pas faire

- Ne gardez pas le plan **uniquement sur le téléphone** : il peut tomber à court de batterie.
- Ne choisissez pas de points de rendez-vous en zone inondable ou près d'immeubles hauts.
- Ne le faites pas pour l'oublier ensuite : **entraînez-vous** et révisez-le chaque année.
