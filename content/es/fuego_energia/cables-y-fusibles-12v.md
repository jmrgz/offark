---
id: fuego_energia-cables-y-fusibles-12v
category: fuego_energia
type: guide
priority: P2
read_time: 4
title: "Electricidad de 12 V: cables, fusibles y conexiones"
tags: [12 V, cable, sección, fusible, batería, inversor, conexiones, voltaje, polímetro, calculadora]
review: cross-checked
sources:
  - Victron Energy — Wiring Unlimited (consultado 2026)
  - "Blue Sea Systems — Circuit protection: fusible a menos de 18 cm de la batería, según ABYC E-11 (consultado 2026)"
  - "Battery University — BU-903: How to Measure State-of-charge (consultado 2026)"
  - Renogy — Connecting the battery before solar panels (consultado 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Amperios = **vatios ÷ 12**"
  - "A 12 V el cable fino **se calienta y pierde**: cortos y gruesos"
  - "**Fusible** en el positivo, a **menos de 20 cm** de la batería"
  - "Rojo **+**, negro **−**; terminales crimpados, no cinta"
  - "Conecta el **+ primero**, el − al final; desconecta al revés"
  - "Inversor a 230 V: **mata igual que un enchufe**"
---

# 🔋 Electricidad de 12 V: cables, fusibles y conexiones

Con una batería de 12 V (de coche, de moto o solar) puedes tener luz, radio y <!-- picto: battery -->
carga de móviles durante meses. 12 V no da calambre peligroso, pero un
**cortocircuito** funde metal y **provoca incendios**. Montaje solar:
[Instalación solar pequeña](solar-basico.md).

## 1. Cuánta corriente

**Amperios = vatios ÷ 12.** <!-- picto: none -->

| Aparato | Vatios | Amperios a 12 V |
|---|---|---|
| Luz LED | 5 | ~0,4 |
| Radio | 10 | ~0,8 |
| Cargador USB doble | 25 | ~2 |
| Nevera de 12 V | 50 | ~4 |
| Inversor con portátil | 100 | ~9 |

## 2. Qué cable

```calculator
id: cable-12v-mm2
inputs:
  - key: metros
    label: Distancia de la batería al aparato (m, solo ida)
    default: 3
    min: 0.1
    step: 0.5
  - key: amperios
    label: Corriente (A)
    default: 5
    min: 0.1
    step: 0.5
    hint: "Vatios ÷ 12."
formula: metros * amperios / 10
output:
  key: mm2
  label: Sección mínima del cable (para perder ≤ 3 %)
  unit: mm²
  decimals: 1
```

Elige la sección comercial **igual o mayor** que el resultado y que aguante la corriente: <!-- picto: none -->

| Sección | Corriente máxima (prudente) | Fusible típico |
|---|---|---|
| 1,5 mm² | 10 A | 7,5–10 A |
| 2,5 mm² | 16 A | 15 A |
| 4 mm² | 20 A | 20 A |
| 6 mm² | 30 A | 25–30 A |
| 10 mm² | 40 A | 40 A |
| 16 mm² | 60 A | 60 A |
| 25 mm² | 80 A | 80 A |
| 35 mm² | 100 A | 100 A |

## 3. Fusibles

1. Un **fusible en el cable positivo**, a **menos de 20 cm** de la batería. <!-- picto: battery -->
2. Elige uno **un poco mayor** que la corriente normal (×1,25) y **menor** que lo
   que aguanta el cable (tabla de arriba). <!-- picto: none -->
3. Cada derivación con cable más fino lleva **su propio fusible** más pequeño. <!-- picto: none -->
4. Si un fusible salta, **busca la causa** antes de cambiarlo, y pon uno del
   **mismo amperaje**. <!-- picto: none -->

## 4. Conexiones

1. **Rojo = positivo (+), negro = negativo (−).** Marca los cables si no tienen color. <!-- picto: none -->
2. Empalmes con **terminales crimpados** o regleta, y tubo termorretráctil o cinta
   aislante por encima. <!-- picto: tools -->
3. En la batería, **terminales de anilla** bien apretados. Un borne flojo se <!-- picto: battery -->
   calienta.
4. Conecta el **positivo primero** y el **negativo al final**. Para desconectar, <!-- picto: none -->
   **el negativo primero**.
5. Pon un **interruptor general** o desconectador cerca de la batería si puedes. <!-- picto: battery -->
6. Sujeta los cables para que no rocen con bordes metálicos. <!-- picto: none -->

## 5. ¿Cuánta carga queda? (batería de plomo)

Mide con un polímetro **en reposo** (2–3 horas sin cargar ni gastar): <!-- picto: battery -->

| Voltios | Carga aproximada |
|---|---|
| 12,7 | 100 % |
| 12,4 | 75 % |
| 12,2 | 50 % — **recarga ya** |
| 12,0 | 25 % |
| 11,9 o menos | Vacía: se está estropeando |

## 6. Batería del coche e inversores

- Con el coche: usa la toma de mechero (suele aguantar **10–15 A**, unos <!-- picto: car -->
  120–180 W) o arranca el motor un rato al aire libre. No dejes la batería tan
  baja que el coche no arranque.
- **Inversor** (12 V → 230 V): lo que sale **mata igual que un enchufe de casa**. <!-- picto: danger -->
  Ponlo **cerca de la batería** con cable grueso y fusible: un inversor de
  1.000 W tira de **unos 90 A**.
- Para cargar móviles y luces, mejor **aparatos de 12 V o USB** directos: se <!-- picto: phone -->
  pierde menos que con un inversor.

## ⚠️ No

- No hagas **puente entre los bornes** con herramientas, anillos o relojes: <!-- picto: none -->
  quítate metales antes de trabajar.
- No pongas un fusible **más grande** ni un clavo o papel de plata en su lugar. <!-- picto: none -->
- No empalmes cables retorciéndolos con cinta para corrientes altas. <!-- picto: none -->
- No uses cable fino de lámpara para la batería ni el inversor. <!-- picto: none -->
- No cargues baterías de plomo en cuartos cerrados ni cerca de llamas o chispas. <!-- picto: none -->

Más: [Baterías y solar](baterias-y-solar.md) · [Cargar el móvil sin red](cargar-movil-sin-red.md).

➕ Más información en Packs: *Appropedia*.
