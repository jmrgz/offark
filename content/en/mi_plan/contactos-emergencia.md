---
id: mi_plan-contactos-emergencia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Emergency contacts
tags: [contacts, phone numbers, emergency, address book, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Family Emergency Communication Plan (accessed 2026)
  - FEMA / Ready.gov — Make a Plan (accessed 2026)
---

# 📞 Emergency contacts

If your phone breaks or runs out of battery, **do you know any number by
heart?** Write the important ones here. They are stored **encrypted on this
phone**.

- Include at least one **out-of-area contact**.
- Write down **landlines** for school, work and services, not just mobiles. <!-- picto: phone -->
- **Copy the list on paper** and keep it in your wallet and go-bag.
- On your phone, save a contact called **"ICE"** (*In Case of Emergency*) so
  responders know whom to call.
- Write down **your country's emergency number** below.

```form
sections:
  - title: "Contacts"
    repeat: true
    fields:
      - { key: name, label: "Name", type: text }
      - { key: relation, label: "Relationship", type: text, hint: "Relative, neighbour, friend, colleague…" }
      - { key: phone, label: "Phone", type: phone }
      - { key: phone2, label: "Other phone", type: phone }
      - { key: out_of_area, label: "Lives outside the area", type: checkbox }
      - { key: notes, label: "Notes", type: textarea, hint: "Has a house key, has a car, knows first aid…" }
  - title: "Local services"
    fields:
      - { key: emergency_number, label: "Emergency number", type: phone, hint: "Your country's number" }
      - { key: police, label: "Local police (non-emergency)", type: phone }
      - { key: fire, label: "Fire service (non-emergency)", type: phone }
      - { key: health_center, label: "GP / health centre", type: phone }
      - { key: hospital, label: "Nearest hospital", type: text }
      - { key: hospital_phone, label: "Hospital phone", type: phone }
      - { key: poison_center, label: "Poison information centre", type: phone }
      - { key: pharmacy, label: "Pharmacy", type: phone }
      - { key: vet, label: "Vet", type: phone }
      - { key: city_hall, label: "Town hall or civil protection", type: phone }
  - title: "Utilities and other"
    fields:
      - { key: power_company, label: "Electricity (faults)", type: phone }
      - { key: gas_company, label: "Gas (emergencies)", type: phone }
      - { key: water_company, label: "Water (faults)", type: phone }
      - { key: insurance, label: "Home insurance (claims)", type: phone }
      - { key: bank_block, label: "Card blocking", type: phone }
      - { key: landlord, label: "Landlord or building manager", type: phone }
      - { key: other, label: "Other", type: textarea }
```

## ⚠️ Don't

- Don't rely only on your phone's address book: make the paper copy.
- Don't write passwords or PINs here.
