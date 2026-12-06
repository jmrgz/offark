---
id: mi_plan-plan-familiar
category: mi_plan
type: template
priority: P0
read_time: 10
title: Family emergency plan
tags: [plan, family, meeting point, contact, communication, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (accessed 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (accessed 2026)
---

# 📋 Family emergency plan

Fill it in **with everyone at home**, while things are calm. What you write <!-- picto: none -->
is stored **encrypted on this phone** and never leaves it unless you export it.

- **Make a paper copy too** for each go-bag and wallet: the phone battery may <!-- picto: none -->
  die.
- Pick **two meeting points** (next to home and outside the neighbourhood) <!-- picto: map -->
  and one **out of town**, away from flood zones and tall buildings.
- Pick an **out-of-area contact**: long-distance calls often get through when <!-- picto: phone -->
  local ones don't. Everyone tells them where they are.
- **Text first**: short messages get through when calls don't.
  Example: *"I'm OK. At [place]."*
- **With no signal at all**: add each other as contacts in OffArk now to
  pass messages by QR ([Messages with no network](../usar_offark/mensajes-sin-red.md)).
- **Practise it** (walk to the meeting point, test the walkie-talkies) and
  **review it once a year**.

More detail in *Emergency contacts*, *Family health* and *Meeting points*. <!-- picto: none -->

```form
sections:
  - title: "People at home"
    repeat: true
    fields:
      - { key: name, label: "Name", type: text }
      - { key: phone, label: "Phone", type: phone }
      - { key: birth_date, label: "Date of birth", type: date }
      - { key: health, label: "Conditions or needs (mobility, hearing…)", type: textarea }
      - { key: meds, label: "Medication and dose (as prescribed by their doctor)", type: textarea }
      - { key: allergies, label: "Allergies", type: textarea }
      - { key: place_name, label: "School or work", type: text }
      - { key: place_address, label: "School or work address", type: text }
      - { key: place_phone, label: "School or work phone", type: phone }
      - { key: pickup, label: "Who picks them up if they can't get home", type: text }
  - title: "Meeting points"
    fields:
      - { key: meet_near, label: "Next to home (fire, building evacuation)", type: text, hint: "Doorway across the street, corner lamp post…" }
      - { key: meet_near_loc, label: "Location next to home", type: location }
      - { key: meet_far, label: "Outside the neighbourhood (can't get home)", type: text, hint: "Library, square, a relative's house…" }
      - { key: meet_far_loc, label: "Location outside the neighbourhood", type: location }
      - { key: meet_out, label: "Out of town (area evacuation)", type: text }
      - { key: meet_out_loc, label: "Out-of-town location", type: location }
  - title: "Out-of-area contact"
    fields:
      - { key: ooa_name, label: "Name", type: text }
      - { key: ooa_phone, label: "Phone", type: phone }
      - { key: ooa_phone2, label: "Alternative phone", type: phone }
      - { key: ooa_notes, label: "Notes (email, other way to reach them)", type: textarea }
  - title: "How we communicate"
    fields:
      - { key: who_alerts, label: "Who tells everyone the meeting point", type: text }
      - { key: emergency_number, label: "Local emergency number", type: phone, hint: "Your country's number" }
      - { key: walkie_main, label: "Walkie-talkie: main channel and sub-code", type: text }
      - { key: walkie_backup, label: "Walkie-talkie: backup channel", type: text }
      - { key: listen_times, label: "Listening times", type: text, hint: "For example, 5 minutes on the hour" }
      - { key: alerts_how, label: "How we get official alerts", type: text, hint: "Radio station, app, SMS…" }
  - title: "Home"
    fields:
      - { key: water_shutoff, label: "Water shut-off valve", type: text }
      - { key: power_panel, label: "Fuse box / breaker panel", type: text }
      - { key: gas_shutoff, label: "Gas shut-off", type: text }
      - { key: extinguisher, label: "Fire extinguisher", type: text }
      - { key: go_bags, label: "Go-bags", type: text }
      - { key: supplies, label: "Water and food supplies", type: text }
      - { key: docs_copies, label: "Document copies", type: text }
      - { key: spare_keys, label: "Spare keys (who has them)", type: text }
  - title: "Pets"
    repeat: true
    fields:
      - { key: pet_name, label: "Name and species", type: text }
      - { key: pet_chip, label: "Microchip number", type: text }
      - { key: pet_vet, label: "Vet", type: text }
      - { key: pet_vet_phone, label: "Vet phone", type: phone }
      - { key: pet_carer, label: "Who's responsible", type: text }
      - { key: pet_shelter, label: "Pet-friendly place to stay", type: text }
  - title: "Insurance"
    repeat: true
    fields:
      - { key: ins_type, label: "Type (home, car, health, life…)", type: text }
      - { key: ins_company, label: "Company", type: text }
      - { key: ins_policy, label: "Policy number", type: text }
      - { key: ins_phone, label: "Claims phone", type: phone }
  - title: "Evacuation"
    fields:
      - { key: route_main, label: "Main route out of the area", type: textarea }
      - { key: route_alt, label: "Alternative route", type: textarea }
      - { key: dest_1, label: "Destination 1 (family, friends, lodging)", type: text }
      - { key: dest_1_loc, label: "Destination 1 location", type: location }
      - { key: dest_1_phone, label: "Destination 1 phone", type: phone }
      - { key: dest_2, label: "Destination 2", type: text }
      - { key: dest_2_loc, label: "Destination 2 location", type: location }
      - { key: dest_2_phone, label: "Destination 2 phone", type: phone }
  - title: "Review"
    fields:
      - { key: reviewed_on, label: "Last reviewed", type: date }
      - { key: practiced, label: "We practised it this year", type: checkbox }
```

## ⚠️ Don't

- Don't keep the plan **only on your phone**: the battery may die.
- Don't pick meeting points in flood zones or next to tall buildings.
- Don't make it and forget it: **practise it** and review it every year.
