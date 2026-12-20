---
id: usar_offark-red-mesh
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Phone-to-phone network and nearby notices (OffArk)
tags: [OffArk, help, mesh network, mesh, Bluetooth, messages, mule, nearby notices, notice board, notices, background, notification, battery, saver mode, using the app, phone-to-phone network]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (accessed 2026): real range depends on the setting and the device"
  - "OffArk — Phone-to-phone network and Nearby notices screens: the app's own texts (2026)"
card:
  - "**Messages → Turn on the phone-to-phone network**: messages travel by themselves over Bluetooth"
  - "Keep the **fixed notification**: without it Android stops the phone-to-phone network"
  - "Remove OffArk's **battery restriction** (once)"
  - "**Nearby notices**: public notices nearby; never your home or your caches"
---

# 📶 Phone-to-phone network and nearby notices

With the **phone-to-phone network** on, your phone passes messages to other phones with
OffArk nearby (about **10–30 m**), over **Bluetooth**, with no internet or
signal. Each message **hops from pocket to pocket** until it reaches its
person.

🧰 [Open Messages](tool:mensajes)

## 1. Turn it on

1. Open **Messages** (or the **Messages · phone-to-phone network** card on Home) → <!-- picto: none -->
   **Turn on the phone-to-phone network**.
2. Grant the permissions: **Nearby devices** (Bluetooth) and notifications.
   Older phones ask for **location**: it is only used to find nearby phones,
   never to know where you are.
3. You will see a **fixed notification**, "OffArk: phone-to-phone network on". Don't remove it:
   it is what lets the phone-to-phone network work with the screen off.

## 2. So the phone doesn't close it

Many phones close apps in the background. Do this **once**:
**Phone-to-phone network settings → Battery: so the phone does not close it**. The app shows
the steps for your brand (Samsung, Xiaomi, Huawei, Oppo…).

🧰 [Phone-to-phone network battery](tool:mensajes?v=mesh-battery) <!-- picto: battery -->

| Mode | How it works |
|---|---|
| **Normal** (recommended) | Always listening a little. Finds phones in seconds, in your pocket too |
| **Saver** | Listens for 10 seconds every 5 minutes. Uses less; messages take longer |

More tips: [Save battery with OffArk](bateria-con-offark.md). <!-- picto: none -->

## 3. Send and follow a message

Write the message → **Send from phone to phone**. It travels by itself when a
phone with OffArk comes near. Follow it in **Sent**:

| Icon | Means |
|---|---|
| 📤 | Waiting for a phone to carry it |
| 🤝 | **Someone is carrying it**: you passed it to another phone |
| 🔁 | **It is on about N phones** (a rough estimate) |
| ✅ | **Delivered**: the recipient opened it. The others delete their copy |
| ⌛ | Expired without arriving |

Whoever carries your message **can't read it** or tell who sent it. <!-- picto: phone -->
**Delivery receipts** and **Count copies** can be switched off in **Phone-to-phone network settings**. You must be contacts first:
[Messages with no network](mensajes-sin-red.md).

## 4. Nearby notices

**Tools → Nearby notices**: short **public** notices that hop from phone to
phone (water, food, danger, missing, help needed, offer…).

🧰 [Open Nearby notices](tool:tablon)

- **New notice**: up to 280 characters. It lasts a few days (2 by default,
  7 at most). The place is **approximate (~100 m)**, exact or none.
- **Anyone** with OffArk nearby can read it and it is **signed**: your
  contacts will know it's you.
- **Delete my notice** sends a delete order, but someone may already have
  read it. **Hide this author** removes their notices from your phone.

## ⚠️ Don't

- Don't post **your home or your caches** in Nearby notices: they are public.
- Don't count on it arriving fast: it can take hours or days. Also agree on
  a [meeting point](../mi_plan/puntos-encuentro.md).
- Don't remove the fixed notification or the Bluetooth permission if you
  want to receive.
