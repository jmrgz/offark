---
id: orientacion-coordenadas
category: orientacion
type: guide
priority: P1
read_time: 3
title: Coordinates
tags: [coordinates, GPS, latitude, longitude, UTM, position, offline, phone]
review: sourced
sources:
  - US Army — FM 3-25.26 Map Reading and Land Navigation, ch. 4 "Grids" (2001)
  - University of New Brunswick (Geodesy) — How does GPS work? (accessed 2026)
  - "Spanish National Geographic Institute (IGN) — Geodetic vertex record 55933 (UTM coordinates in ED50 and ETRS89), accessed 2026"
---

# 📍 Coordinates

Coordinates tell you **where you are** to within metres. Use them to get back to
a place, guide someone, or mark it on a paper map.

## 1. Getting them from your phone with no data

**GPS works with no signal and no data**: it only listens to the satellites.

1. Turn on **location**. Get under open sky (away from tall buildings).
2. Open **OffArk's GPS** (Tools → GPS), the [map](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
   (long-press your position) or another offline maps app from Packs.
3. Wait: without data, the **first fix** can take several minutes. <!-- picto: wait -->
4. Check the **accuracy** (± m). Wait until it drops.
5. **Write them down on paper** with the time. Then turn location off to save
   battery ([Save phone battery](../fuego_energia/ahorrar-bateria.md)).

In airplane mode, on many phones GPS still works if you turn location back on.
Test it on yours **beforehand**.

🧰 [Show my coordinates (GPS)](tool:gps) · [Save this spot to my points](tool:mapa?v=punto&gps=1)

## 2. Latitude and longitude

| | What it measures | Range |
|---|---|---|
| **Latitude** | North or south of the equator | 0–90° N / S |
| **Longitude** | East or west of Greenwich | 0–180° E / W |

**Latitude comes first.** A **negative** number means **south** or **west**.

| Format | Example (Puerta del Sol, Madrid) |
|---|---|
| Decimal degrees | 40.4168, −3.7038 |
| Degrees, minutes, seconds | 40° 25′ 00″ N, 3° 42′ 14″ W |

| A change of… | Is about… |
|---|---|
| 1° of latitude | 111 km |
| 0.01° | 1.1 km |
| 0.0001° | 11 m |
| 1′ (minute) | 1.85 km |
| 1″ (second) | 31 m |

In longitude, distances shrink as you move away from the equator.

## 3. UTM: coordinates in metres

This is the grid on topographic maps. Example: **30T 440300 4474250**

| Part | Means |
|---|---|
| **30T** | Zone (6° strips) and band |
| **440300** | X: metres **east** |
| **4474250** | Y: metres **north** (from the equator) |

- 100 in X or Y = **100 m**. Easy to measure on the map. <!-- picto: map -->
- Mainland Spain uses zones **29, 30 and 31**; the Canary Islands, **27–28**.
- Set the app to the **same format** as your map (Settings → coordinate <!-- picto: map -->
  format).

## ⚠️ Don't

- Mix formats when reading or reading out: always say which one you're using.
- Use coordinates from an old map without checking its **datum** (in the
  margin): old Spanish maps in **ED50** are offset by about **200 m** from GPS
  (WGS84/ETRS89); in Madrid, about 110 m in X and 210 m in Y.
- Leave GPS on all day if you have no way to charge your phone.

➕ More in Packs: the maps of your area, which open in OffArk's [Map](tool:mapa).
