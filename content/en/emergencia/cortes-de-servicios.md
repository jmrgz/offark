---
id: emergencia-cortes-de-servicios
category: emergencia
type: decision
priority: P0
read_time: 1
title: No power, water, internet or payments
tags: [outage, blackout, no power, no water, no internet, no signal, no phone, bank, card, mobile payment apps, ATM, outage notice]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages, Water, Financial Preparedness
  - European Commission — Preparedness Union Strategy, JOIN(2025) 130
---

# 🔌 No power, water, internet or payments

Answer and I'll take you to the steps for your case: **if it has already
happened** or **if you've been warned** it's going to happen.

```decision
start: q1
nodes:
  q1: { ask: "Has the outage already started?", yes: n1, no: s1 }
  n1: { ask: "Has the power gone out?", yes: now_power, no: n2 }
  n2: { ask: "Is tap water off or not safe?", yes: now_water, no: n3 }
  n3: { ask: "No internet or no phone signal?", yes: now_net, no: now_pay }
  s1: { ask: "Have you been warned of a power cut?", yes: soon_power, no: s2 }
  s2: { ask: "Of a water outage?", yes: soon_water, no: s3 }
  s3: { ask: "Of an internet or phone network outage?", yes: soon_net, no: soon_pay }
  now_power:  { result: "Power outage: what to do now.", guide: apagon }
  now_water:  { result: "Water outage: what to do now.", guide: corte-de-agua }
  now_net:    { result: "No internet or phone: what to do now.", guide: sin-internet-ni-movil }
  now_pay:    { result: "No cards, banking or mobile payments: what to do now.", guide: sin-pagos-con-tarjeta }
  soon_power: { result: "Before a power cut: get ready.", guide: aviso-corte-de-luz }
  soon_water: { result: "Before a water outage: get ready.", guide: aviso-corte-de-agua }
  soon_net:   { result: "Before an internet or phone outage: get ready.", guide: aviso-caida-de-internet }
  soon_pay:   { result: "Before a payments outage: get ready.", guide: aviso-caida-de-pagos }
```

## It has already happened

- [Power outage](apagon.md) <!-- picto: none -->
- [Water outage](corte-de-agua.md) <!-- picto: none -->
- [No internet or phone](sin-internet-ni-movil.md) <!-- picto: none -->
- [No cards, banking or mobile payments](sin-pagos-con-tarjeta.md) <!-- picto: none -->

## You've been warned

- [Before a power cut](../preparacion/aviso-corte-de-luz.md) <!-- picto: none -->
- [Before a water outage](../preparacion/aviso-corte-de-agua.md) <!-- picto: none -->
- [Before an internet or phone outage](../preparacion/aviso-caida-de-internet.md) <!-- picto: none -->
- [Before a payments outage](../preparacion/aviso-caida-de-pagos.md) <!-- picto: none -->

One outage often brings another: **without power**, within a few hours <!-- picto: none -->
water in buildings with pumps, phone masts, ATMs and card terminals can
fail. Check those guides too.
