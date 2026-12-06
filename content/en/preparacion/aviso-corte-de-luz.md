---
id: preparacion-aviso-corte-de-luz
category: preparacion
type: checklist
priority: P0
read_time: 3
title: Before a power cut
tags: [outage notice, planned outage, blackout, power, get ready, charge, fridge]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages
  - CDC — Food Safety During a Power Outage
  - European Commission — Preparedness Union Strategy, JOIN(2025) 130
card:
  - "**Charge** phones, power banks and flashlights"
  - "**Store water**: without power, the building's pump may stop"
  - "Freeze bottles and **turn the fridge colder**"
  - "Take out **cash** and fill up the tank"
  - "Medical devices or cold medicines: **backup plan**"
  - "Download **your map area** in OffArk"
---

# ⚡ Before a power cut

```decision
start: q1
nodes:
  q1: { ask: "Has the power already gone out?", yes: now, no: soon }
  now:  { result: "Go to what's urgent: what to do in a power outage.", guide: apagon }
  soon: { result: "Carry on with the list below and tick what you do." }
```

You've been warned of a power cut (planned, for works, because of a storm…). <!-- picto: none -->
Tick things off as you go: it's saved on your phone.

## Is the notice real?

- Companies give notice by letter, a sign in the entrance hall or on their website. <!-- picto: none -->
  Check it **on their website or official phone number**, not the link or
  number in the message.
- No real company asks you to pay or give details to avoid a power cut.

## Power and light

- [ ] Charge **phones, power banks** and any battery-powered device
- [ ] Flashlights or lamps **on batteries**, one per person, and spare batteries
- [ ] Radio on batteries or wind-up, and know where it is
- [ ] If you have a generator: **outdoors only**, with fuel stored away from where you live <!-- picto: none -->

## Water

- [ ] Fill bottles and saucepans: in buildings with a **pump**, upper floors lose water without power
- [ ] Fill the bathtub or buckets for the toilet and for cleaning

## Food and cold

- [ ] Set the fridge and freezer **to the coldest setting** a few hours before
- [ ] Freeze bottles of water: they keep things cold and you can drink them later
- [ ] Have food you can eat **without cooking** for the length of the outage
- [ ] If you cook with fire or a camping stove: **outdoors only**

## Health

- [ ] Electric medical devices (oxygen, ventilator…): charged batteries and a place with power to go to <!-- picto: doctor -->
- [ ] Medicines that go in the fridge: cool box and ice packs
- [ ] Let older neighbours or those who live alone know <!-- picto: elderly -->

## Money, car and home

- [ ] Take out **cash** in small notes: card terminals and ATMs may fail
- [ ] Fill up the **tank** of the car: petrol stations need power
- [ ] Learn to open the electric garage door, shutter or gate **by hand** <!-- picto: none -->
- [ ] Computer and TV: save your work and **unplug** them before the outage

## On your phone

- [ ] Download **your map area** in OffArk: [offline maps](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Write down important phone numbers on paper: [emergency contacts](../mi_plan/contactos-emergencia.md)

## ⚠️ Don't

- Use lifts close to the time of the outage.
- Run a generator, barbecue or brazier **inside** the house or garage.

When the outage comes: [what to do in a power outage](../emergencia/apagon.md).
