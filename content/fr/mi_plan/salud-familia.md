---
id: mi_plan-salud-familia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Santé de la famille
tags: [santé, médicaments, allergies, groupe sanguin, médecin, modifiable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consulté en 2026)
  - FEMA / Ready.gov — Financial Preparedness, documents médicaux (consulté en 2026)
usb:
  - zim: wikipedia_en_medicine_maxi
---

# 🩺 Santé de la famille

En cas d'urgence, vous pouvez être pris en charge par quelqu'un qui ne vous connaît pas,
ou votre médecin peut être indisponible. Cette fiche lui donne **l'essentiel en une
minute**. Elle est enregistrée **chiffrée sur ce téléphone**.

- Copiez les médicaments et la dose **exactement comme le médecin les a prescrits**
  (idéalement à partir de l'ordonnance ou du compte rendu). Cette appli ne donne pas de doses.
- Indiquez le **groupe sanguin seulement si vous l'avez sur un compte rendu** ; sinon, laissez-le <!-- picto: none -->
  vide.
- Gardez une **copie des ordonnances et des comptes rendus** avec les documents importants.
- Mettez-la à jour **chaque fois qu'un traitement change**.

```form
sections:
  - title: "Personne"
    repeat: true
    fields:
      - { key: name, label: "Nom", type: text }
      - { key: birth_date, label: "Date de naissance", type: date }
      - { key: blood_type, label: "Groupe sanguin (s'il figure sur un compte rendu)", type: text }
      - { key: conditions, label: "Maladies chroniques ou problèmes de santé", type: textarea }
      - { key: meds, label: "Médicaments et doses (tels que prescrits par son médecin)", type: textarea, hint: "Nom, dose, quand le prendre" }
      - { key: meds_cold, label: "Besoin de médicaments au froid (insuline…)", type: checkbox }
      - { key: allergies, label: "Allergies (médicaments, aliments, piqûres)", type: textarea }
      - { key: devices, label: "Appareils ou aides (lunettes, appareil auditif, fauteuil, oxygène…)", type: textarea }
      - { key: health_card, label: "Carte de santé ou assurance maladie (numéro)", type: text }
      - { key: doctor, label: "Médecin traitant ou spécialiste", type: text }
      - { key: doctor_phone, label: "Téléphone du médecin", type: phone }
      - { key: hospital, label: "Hôpital de référence", type: text }
      - { key: vaccines, label: "Vaccins (tétanos : date de la dernière dose)", type: date }
      - { key: notes, label: "Autres notes pour la personne qui le prend en charge", type: textarea }
```

## ⚠️ À ne pas faire

- Ne calculez ni ne modifiez de doses de votre propre chef : notez ce que dit l'ordonnance.
- Ne laissez pas l'unique copie sur le téléphone : gardez-en une sur papier dans le sac.

➕ Plus d'infos dans Packs : *Wikipedia (médecine)*.
