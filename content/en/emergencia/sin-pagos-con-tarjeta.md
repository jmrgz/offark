---
id: emergencia-sin-pagos-con-tarjeta
category: emergencia
type: guide
priority: P1
read_time: 3
title: No cards, banking or mobile payments
tags: [bank, online banking, card, mobile payment apps, ATM, card terminal, cash, payments, bank outage, money]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - European Commission — Preparedness Union Strategy, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — SMS and phone call fraud
card:
  - "Pay in **cash**; ATMs and card terminals may fail at the same time"
  - "First **water, food, medicines** and what can't wait"
  - "Write down on paper **what you pay and what you owe**"
  - "Your bank **never** asks for passwords or your PIN by text or call"
  - "Split your cash and **don't show it**"
  - "When it's back: **check your transactions**"
---

# 💳 No cards, banking or mobile payments

```decision
start: q1
nodes:
  q1: { ask: "Have payments already stopped working?", yes: now, no: soon }
  now:  { result: "Carry on with the steps below." }
  soon: { result: "You've been warned: get ready beforehand.", guide: aviso-caida-de-pagos }
```

## Now

1. Pay in **cash**. Without power or network, card terminals, ATMs, <!-- picto: money -->
   online banking and mobile payments can all fail at the same time.
2. Spend first on what **can't wait**: water, food, medicines and, <!-- picto: none -->
   if you need it, fuel.
3. Use **small notes and coins**: nobody may have change. <!-- picto: none -->
4. If a shop lets you pay later, both of you **write it down** on paper: <!-- picto: none -->
   what, how much and the date.

## If an ATM works

- Take out just enough for a few days and **don't queue at night** or alone.
- Cover the keypad when you enter your PIN.
- If the ATM keeps your card or doesn't give you the money, **write down** <!-- picto: none -->
  the time, place and amount to claim later.

## Bills and pending payments

- Direct debits are usually charged **when the system is back**: <!-- picto: none -->
  don't pay them twice another way.
- Keep receipts and proof of payment: they'll be useful if you're charged twice.

## Looking after your money

- **Split** your cash between wallet, pocket and home.
- Don't show it or say how much you have.
- No money? Swap or share: [barter and cash](../comunidad/trueque-y-efectivo.md).

## When it's back

1. Check **the transactions** on your accounts and cards.
2. If you see a charge you don't recognise, call your bank on the number **on
   your card or its website**, never the one in a message you received.

## ⚠️ Don't

- Give passwords, PINs or codes by text, call or email, even if they claim to be your <!-- picto: none -->
  bank "to restore the service": it's a scam. More in
  [scams after disasters](../seguridad/estafas-tras-desastres.md).
- Carry all your cash together or keep your PIN with your card.
