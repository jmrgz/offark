---
id: preparacion-aviso-caida-de-pagos
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Before a payments outage
tags: [notice, bank, online banking, card, mobile payment apps, ATM, cash, payments, get ready, money]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - European Commission — Preparedness Union Strategy, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — SMS and phone call fraud
card:
  - "**Cash** for a few days of basic shopping, in small notes"
  - "Pay for urgent things **beforehand** and fill up the tank"
  - "Medicines and food for **a few days**"
  - "On paper: your bank's **card blocking** phone number"
  - "A notice asking for passwords or money is **a scam**"
---

# 🏦 Before a payments outage

```decision
start: q1
nodes:
  q1: { ask: "Have payments already stopped working?", yes: now, no: soon }
  now:  { result: "Go to what's urgent: what to do with no cards or mobile payments.", guide: sin-pagos-con-tarjeta }
  soon: { result: "Carry on with the list below and tick what you do." }
```

You've been warned that cards, online banking or mobile payments may <!-- picto: none -->
fail (bank maintenance, a planned power cut, a network outage…).

## Is the notice real?

- Check it in **your bank's app or website**, logging in yourself, not from the <!-- picto: none -->
  link in the message.
- A notice asking for **passwords, your PIN, a code or to move your money** to <!-- picto: none -->
  another account is a scam: [scams after disasters](../seguridad/estafas-tras-desastres.md).

## Cash

- [ ] Take out **cash** for a few days of basic shopping
- [ ] In **small notes and coins**
- [ ] Split it: some at home and some in your go bag

More in [barter and cash](../comunidad/trueque-y-efectivo.md).

## Pay beforehand

- [ ] Buy **medicines** and basic food for a few days
- [ ] Fill up the **tank** of the car
- [ ] Pay in advance anything urgent that can only be paid by card or online

## Details on paper

- [ ] Your bank's **card blocking** phone number (from the back of the card or its website)
- [ ] Phone number and address of your **branch**
- [ ] Never your PIN or passwords on the same paper or with the card

When payments fail: [what to do with no cards or mobile payments](../emergencia/sin-pagos-con-tarjeta.md).
