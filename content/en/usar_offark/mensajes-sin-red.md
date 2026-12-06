---
id: usar_offark-mensajes-sin-red
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Messages with no network (OffArk)
tags: [OffArk, help, messages, QR, no signal, Bluetooth, mesh, mesh network, mule, encrypted, I'm OK, SOS, using the app, phone-to-phone network]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (accessed 2026): real range depends on the setting and the device"
  - "Reticulum / LXMF — paper message format (lxm://), public specification (accessed 2026)"
card:
  - "**Beforehand**: add each other as contacts in person (My contact QR)"
  - "Read the **check code** aloud: it must match"
  - "No network: **Write** → Create QR → they take a **photo**"
  - "A message for someone else: **carry it** and show them the QR"
---

# ✉️ Messages with no network

With no signal or internet, OffArk can pass messages **from phone to <!-- picto: phone -->
phone**. They are **encrypted**: only the person they are for can read them.

🧰 [Open Messages](tool:mensajes)

## 1. Beforehand: add each other as contacts

Do it **in person**, now, with family and neighbours.

1. **Tools → Messages → My contact QR**. Show it to the other person.
2. They tap **Add contact** and take a photo of it.
3. Read the **check code** aloud: it must match. If it doesn't, don't save it.
4. Swap and repeat.

## 2. Messages by QR

1. **Write**, or the quick buttons **I'm OK** and **SOS with position**.
2. Choose the contact → **Create QR**. A full-screen QR appears. <!-- picto: none -->
3. The other person: **Messages → Photo of a QR** (or the phone's camera).
4. You can also **Save image** or **Share as text** and show it, print it or
   pass it on any way you can.

If you get a message **for someone else**, it stays in **Carrying for <!-- picto: none -->
others**. You can't read it. Show its QR to the person it is for, or to
someone heading their way: that's how a message **hops from hand to hand**.

## 3. The automatic phone-to-phone network

With the **phone-to-phone network** on, phones with OffArk pass messages to each other
**by themselves over Bluetooth**, with no network or wifi. When you pass
another OffArk (a few metres away, about 10–30 m depending on the place), the
phones connect for a few seconds and swap what the other is missing. The
message goes from pocket to pocket until someone meets its recipient.

1. **Messages → Turn on the phone-to-phone network** and grant the permissions.
2. When you write, tap **Send from phone to phone** (or **By QR (no network)**).
3. Follow it in **Sent**: 🤝 someone is carrying it · 🔁 on about N phones · <!-- picto: phone -->
   ✅ delivered.

How to turn it on, keep the phone from closing it, battery and the notice <!-- picto: none -->
board: [Phone-to-phone network and notice board](red-mesh.md).

**Privacy:** whoever carries your message **can't read it** or tell who sent <!-- picto: none -->
it. A nearby device can only notice that "there's an OffArk around". The 🔁
counter doesn't say who or where.

QR codes always keep working as **plan B**.

## ⚠️ Don't

- Don't add a contact if the check code **doesn't match**.
- Don't count on it arriving fast: it can take hours or days. Also agree on
  a [meeting point](../mi_plan/puntos-encuentro.md).
- Don't write anything you wouldn't want others to see if your unlocked
  phone is stolen. Set a [PIN](proteger-mis-datos.md).

See also: [SOS and distress signals](../senales/sos-y-senales.md) · [Family plan](../mi_plan/plan-familiar.md)
