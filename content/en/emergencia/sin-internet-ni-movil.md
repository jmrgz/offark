---
id: emergencia-sin-internet-ni-movil
category: emergencia
type: guide
priority: P0
read_time: 3
title: No internet or phone
tags: [no internet, no signal, no phone, network outage, phone masts, wifi, mobile data, sms, radio, communications]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Power Outages (communications)
  - European Commission — Preparedness Union Strategy, JOIN(2025) 130
card:
  - "Check what's down: **wifi, data or calls**; each has a different way out"
  - "**Texts** before calls: they get through with less network"
  - "Save battery: **airplane mode** if there's no network at all"
  - "Get news from a battery or car **radio**"
  - "Stick to your family plan's **meeting point and time**"
  - "Cards and ATMs may fail: use **cash**"
---

# 📵 No internet or phone

```decision
start: q1
nodes:
  q1: { ask: "Is the network already down?", yes: now, no: soon }
  now:  { result: "Carry on with the steps below." }
  soon: { result: "You've been warned: get ready before it goes down.", guide: aviso-caida-de-internet }
```

## Now

1. Check **what's down**: no wifi, no mobile data, or no calls at all? <!-- picto: none -->
   If only your home wifi is down, mobile data may still work.
2. If there's a **power outage**, the router won't work: use mobile data. <!-- picto: none -->
   Phone masts hold out for a few hours on batteries and may then fail.
3. To reach your people, **short texts** are better than calls: they get <!-- picto: none -->
   through with less network and arrive when it comes back for a moment.
4. **Emergency calls** may get through even if your own provider has no <!-- picto: none -->
   signal, as long as there's a mast nearby.

## Battery

- With no network at all, the phone drains fast searching for it: turn on <!-- picto: none -->
  **airplane mode** and switch it off every so often to see if it's back.
- Lower the brightness and close what you're not using: [save battery](../fuego_energia/ahorrar-bateria.md).

## Getting news

- **FM or AM radio** on batteries, wind-up or in the car: [listening to the radio in an emergency](../senales/escuchar-radio-emergencia.md).
- Ask neighbours and at the town hall, health centres or firefighters.
- **Don't spread rumours**: only pass on what comes from an official source.

## Finding each other without phones

1. If you have a **meeting point and time**, stick to them: [meeting points](../mi_plan/puntos-encuentro.md).
2. If you leave home, leave a **note on the door** or inside: where you're <!-- picto: none -->
   going and when you'll be back.
3. Your family's phone numbers, **written on paper**: [emergency contacts](../mi_plan/contactos-emergencia.md).

## What still works in OffArk

- The guides, the map with your areas and the tools: they don't need internet. <!-- picto: map -->
- **Messages with no network** with nearby phones: [messages with no network](../usar_offark/mensajes-sin-red.md).

## If it lasts days

- Cards, mobile payment apps and ATMs may fail without a network: [no cards or mobile payments](sin-pagos-con-tarjeta.md). <!-- picto: none -->
- Organise with your neighbours: who has a radio, who goes for news and when.

## ⚠️ Don't

- Call again and again: it clogs what little network is left and drains the battery.
- Believe messages asking for details or money "to restore the line": <!-- picto: none -->
  [scams after disasters](../seguridad/estafas-tras-desastres.md).
