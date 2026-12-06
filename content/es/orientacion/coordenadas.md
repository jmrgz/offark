---
id: orientacion-coordenadas
category: orientacion
type: guide
priority: P1
read_time: 3
title: Coordenadas
tags: [coordenadas, GPS, latitud, longitud, UTM, posición, sin datos, móvil]
review: sourced
sources:
  - Ejército de EE. UU. — FM 3-25.26 Map Reading and Land Navigation, cap. 4 "Grids" (2001)
  - Universidad de New Brunswick (Geodesia) — How does GPS work? (consultado 2026)
  - "Instituto Geográfico Nacional — Reseña del vértice geodésico 55933 (coordenadas UTM en ED50 y ETRS89), consultado 2026"
---

# 📍 Coordenadas

Unas coordenadas dicen **dónde estás** con precisión de metros. Sirven para
volver a un sitio, guiar a alguien o anotarlo en el mapa de papel.

## 1. Sacarlas del móvil sin datos

El **GPS funciona sin cobertura ni datos**: solo escucha a los satélites.

1. Activa la **ubicación**. Sal a cielo abierto (lejos de edificios altos).
2. Abre el **GPS de OffArk** (Herramientas → GPS), el [mapa](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
   (pulsación larga en tu posición) u otra app de mapas offline de Packs.
3. Espera: sin datos, la **primera posición** puede tardar varios minutos. <!-- picto: wait -->
4. Mira el **margen de error** (± m). Espera a que baje.
5. **Apúntalas en papel** con la hora. Luego apaga la ubicación para ahorrar
   batería ([Ahorrar batería del móvil](../fuego_energia/ahorrar-bateria.md)).

En modo avión, en muchos móviles el GPS sigue funcionando si vuelves a activar
la ubicación. Pruébalo **antes** con el tuyo.

🧰 [Ver mis coordenadas (GPS)](tool:gps) · [Guardar este sitio en mis puntos](tool:mapa?v=punto&gps=1)

## 2. Latitud y longitud

| | Qué mide | Rango |
|---|---|---|
| **Latitud** | Norte o sur del ecuador | 0–90° N / S |
| **Longitud** | Este u oeste de Greenwich | 0–180° E / O |

Se escribe **primero la latitud**. Un número **negativo** es **sur** u **oeste**.

| Formato | Ejemplo (Puerta del Sol, Madrid) |
|---|---|
| Grados decimales | 40.4168, −3.7038 |
| Grados, minutos, segundos | 40° 25′ 00″ N, 3° 42′ 14″ O |

| Cambio de… | Son unos… |
|---|---|
| 1° de latitud | 111 km |
| 0,01° | 1,1 km |
| 0,0001° | 11 m |
| 1′ (minuto) | 1,85 km |
| 1″ (segundo) | 31 m |

En longitud, las distancias se acortan al alejarse del ecuador.

## 3. UTM: coordenadas en metros

Es la cuadrícula de los mapas topográficos. Ejemplo: **30T 440300 4474250**

| Parte | Significa |
|---|---|
| **30T** | Zona (franjas de 6°) y banda |
| **440300** | X: metros hacia el **este** |
| **4474250** | Y: metros hacia el **norte** (desde el ecuador) |

- 100 en X o en Y = **100 m**. Fácil para medir sobre el mapa. <!-- picto: map -->
- España peninsular usa las zonas **29, 30 y 31**; Canarias, **27–28**.
- Pon la app en el **mismo formato** que tu mapa (Ajustes → formato de <!-- picto: map -->
  coordenadas).

## ⚠️ No

- Mezclar formatos al leer o dictar: di siempre cuál usas.
- Usar coordenadas de un mapa antiguo sin mirar su **datum** (en el margen):
  los mapas españoles antiguos en **ED50** se desplazan unos **200 m** respecto
  al GPS (WGS84/ETRS89); en Madrid, unos 110 m en X y 210 m en Y.
- Dejar el GPS encendido todo el día si no hay forma de cargar el móvil.

➕ Más información en Packs: los mapas de tu zona, que se abren en el [Mapa](tool:mapa) de OffArk.
