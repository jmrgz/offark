---
id: mi_plan-contactos-emergencia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Contacts d'urgence
tags: [contacts, téléphones, urgences, répertoire, modifiable]
review: sourced
sources:
  - FEMA / Ready.gov — Family Emergency Communication Plan (consulté en 2026)
  - FEMA / Ready.gov — Make a Plan (consulté en 2026)
---

# 📞 Contacts d'urgence

Si le téléphone casse ou n'a plus de batterie, **connaîtriez-vous un numéro par
cœur ?** Notez ici les plus importants. Ils sont enregistrés **chiffrés sur ce téléphone**.

- Incluez au moins un **contact hors de votre zone**.
- Notez les **téléphones fixes** de l'école, du travail et des services, pas seulement les portables. <!-- picto: phone -->
- **Copiez la liste sur papier** et gardez-la dans votre portefeuille et dans votre sac.
- Sur le téléphone, enregistrez un contact nommé **« ICE »** (*In Case of Emergency*)
  pour que les services d'urgence sachent qui prévenir.
- Notez ci-dessous le **numéro d'urgence de votre pays**.

```form
sections:
  - title: "Personnes à contacter"
    repeat: true
    fields:
      - { key: name, label: "Nom", type: text }
      - { key: relation, label: "Lien", type: text, hint: "Famille, voisin, ami, collègue…" }
      - { key: phone, label: "Téléphone", type: phone }
      - { key: phone2, label: "Autre téléphone", type: phone }
      - { key: out_of_area, label: "Vit hors de la zone", type: checkbox }
      - { key: notes, label: "Notes", type: textarea, hint: "A la clé de la maison, de la voiture, connaît les premiers secours…" }
  - title: "Services locaux"
    fields:
      - { key: emergency_number, label: "Numéro d'urgence", type: phone, hint: "Celui de votre pays" }
      - { key: police, label: "Police locale (hors urgences)", type: phone }
      - { key: fire, label: "Pompiers (hors urgences)", type: phone }
      - { key: health_center, label: "Centre de santé", type: phone }
      - { key: hospital, label: "Hôpital le plus proche", type: text }
      - { key: hospital_phone, label: "Téléphone de l'hôpital", type: phone }
      - { key: poison_center, label: "Centre antipoison", type: phone }
      - { key: pharmacy, label: "Pharmacie", type: phone }
      - { key: vet, label: "Vétérinaire", type: phone }
      - { key: city_hall, label: "Mairie ou protection civile", type: phone }
  - title: "Fournisseurs et autres"
    fields:
      - { key: power_company, label: "Fournisseur d'électricité (pannes)", type: phone }
      - { key: gas_company, label: "Gaz (urgences)", type: phone }
      - { key: water_company, label: "Eau (pannes)", type: phone }
      - { key: insurance, label: "Assurance habitation (sinistres)", type: phone }
      - { key: bank_block, label: "Opposition carte bancaire", type: phone }
      - { key: landlord, label: "Propriétaire ou syndic", type: phone }
      - { key: other, label: "Autres", type: textarea }
```

## ⚠️ À ne pas faire

- Ne vous fiez pas uniquement au répertoire du téléphone : faites la copie sur papier.
- N'écrivez pas de mots de passe ni de codes PIN ici.
