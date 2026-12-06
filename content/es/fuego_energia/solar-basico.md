---
id: fuego_energia-solar-basico
category: fuego_energia
type: calculator
priority: P2
read_time: 4
title: Instalación solar pequeña de 12 V
tags: [solar, placa, panel, batería, 12 V, regulador, Wh, Ah, calculadora, autonomía]
review: sourced
sources:
  - Penn State, AE 868 Commercial Solar Electric Systems — Stand-alone system sizing (consultado 2026)
  - "NREL — PVWatts Version 5 Manual (2014): pérdidas del sistema por defecto 14 %"
  - Morningstar Corp. — Basic System Sizing Design Concepts (2022)
  - Comisión Europea, JRC — PVGIS 5.2, irradiación mensual 2015–2020 (consultado 2026)
  - Victron Energy — Wiring Unlimited y fichas de baterías LiFePO4 12,8 V Smart (consultado 2026)
  - Renogy — Connecting the battery before solar panels (consultado 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# ☀️ Instalación solar pequeña de 12 V

Una placa, un **regulador**, una batería y aparatos de 12 V (luces LED, <!-- picto: solar_panel -->
radio, cargador USB). Para tener algo de luz y cargar móviles sin red.

![Esquema: placa, regulador, batería y consumos](../../_assets/fuego_energia/solar-12v.svg)

## 1. Calcula lo que gastas al día (Wh)

**Vatios × horas de uso = Wh.** Los vatios vienen en la etiqueta. <!-- picto: none -->

| Aparato | Ejemplo | Wh/día |
|---|---|---|
| Carga de un móvil | Batería de 4.000 mAh (≈ 15 Wh) | **~15–20** |
| Bombilla LED 12 V de 5 W | 4 horas | **20** |
| Radio de 2 W | 3 horas | **6** |
| Portátil de 50 W | 2 horas | **100** |

Suma todo. Ejemplo: 2 móviles + 2 luces 4 h + radio ≈ **90 Wh/día**. <!-- picto: none -->

## 2. Calculadora: placa

```calculator
id: solar-panel-w
inputs:
  - key: wh
    label: Consumo (Wh al día)
    default: 90
    min: 1
  - key: hsp
    label: Horas de sol pico
    default: 2.5
    min: 0.5
    step: 0.5
    hint: "Del peor mes, no horas de luz. Invierno: muy pocas."
constants:
  rendimiento: 0.7
formula: wh / (hsp * rendimiento)
output:
  key: w
  label: Placa necesaria
  round: up
  unit: W
```

**Horas de sol pico** = horas equivalentes a sol pleno. Un día de invierno <!-- picto: none -->
con 9 h de luz puede dar solo **1–3**. Calcula con el **peor mes** que vayas a
usarla.

| Lugar (placa inclinada como la latitud) | Diciembre | Junio |
|---|---|---|
| Sevilla | ~4,5 | ~7 |
| Madrid | ~4 | ~7 |
| A Coruña | ~2,7 | ~5 |
| Berlín | ~1,4 | ~5 |

Son **medias**: hay semanas nubladas mucho peores. Por eso la calculadora
parte de 2,5.

El **0,7** del cálculo junta las pérdidas de la instalación (~14 %) y lo que <!-- picto: none -->
se pierde al cargar y descargar la batería (~20 % en plomo).

## 3. Calculadora: batería

```calculator
id: solar-bateria-ah
inputs:
  - key: wh
    label: Consumo (Wh al día)
    default: 90
    min: 1
  - key: dias
    label: Días sin sol que debe aguantar
    default: 3
    min: 1
    hint: "3–5 días es lo habitual."
  - key: dod
    label: Descarga máxima (%)
    default: 50
    min: 20
    max: 90
    step: 10
    hint: "Plomo-ácido o AGM: 50. Litio LiFePO4: 80."
constants:
  voltios: 12
formula: wh * dias / (voltios * dod / 100)
output:
  key: ah
  label: Batería de 12 V
  round: up
  unit: Ah
```

| Consumo | Placa (2,5 h sol) | Batería plomo, 3 días |
|---|---|---|
| 50 Wh | ~29 W | ~25 Ah |
| 90 Wh | ~52 W | ~45 Ah |
| 200 Wh | ~115 W | ~100 Ah |

La descarga máxima (50 % plomo, 80 % litio) es lo que recomiendan los <!-- picto: none -->
fabricantes: descargar menos alarga la vida de la batería.

## 4. Montaje

1. Placa **mirando al sur** (en el hemisferio norte; al norte en el sur), <!-- picto: solar_panel -->
   inclinada más o menos **como tu latitud**, **sin ninguna sombra**.
2. **Siempre** un **regulador de carga** entre placa y batería. Conecta
   **primero la batería** al regulador, luego la placa.
3. Un **fusible** en el cable positivo, **lo más cerca posible** de la batería.
4. Cables **cortos y gruesos**: a 12 V, el cable fino se calienta y pierde
   mucha energía.
5. Batería de plomo: en sitio **ventilado** (suelta hidrógeno al cargar) y <!-- picto: none -->
   **fuera de la vivienda** si puedes.

Para desmontar, al revés: **primero la placa**, luego la batería. Si el manual
de tu regulador dice otra cosa, manda el manual.

## ⚠️ No

- Conectar la placa **directamente** a la batería sin regulador.
- Hacer **cortocircuito** en los bornes: una batería de coche funde una llave
  y quema.
- Descargar del todo una batería de plomo: se estropea en pocos ciclos.
- Cargar baterías de litio **por debajo de 0 °C** (algunas, por debajo de
  5 °C: mira su ficha) ni si están hinchadas.
- Fumar o hacer chispas junto a baterías de plomo cargando.

Más: [Baterías y solar](baterias-y-solar.md) ·
[Cargar el móvil sin red](cargar-movil-sin-red.md) ·
[Ahorrar batería](ahorrar-bateria.md).

➕ Más información en Packs: *Appropedia*.
