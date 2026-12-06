---
id: agua-cuanta-guardar
category: agua
type: calculator
priority: P0
read_time: 2
title: Cuánta agua guardar
tags: [agua, reserva, almacenar, calculadora, 72 horas]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - FEMA / Ready.gov — Build a Kit
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130 (autosuficiencia mínima de 72 h)
  - "Proyecto Esfera — Manual Esfera (2018), norma de abastecimiento de agua: supervivencia 2,5–3 L/día; mínimo 15 L/día con higiene y cocina"
  - "OMS/WEDC — Nota técnica n.º 9 para emergencias (2013): cuánta agua se necesita"
  - "Suiza, Oficina Federal de Abastecimiento Económico del País (BWL) — Notvorrat: 9 L por persona (3 L/día para beber y cocinar)"
  - AAHA — Fluid Therapy Guidelines for Dogs and Cats (2024) y Merck Veterinary Manual — Maintenance Fluid Plan (agua de mascotas)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**4 litros por persona y día** (beber y algo de higiene)"
  - "**Mínimo 3 días**; si tienes espacio, más"
  - "Ejemplo: 4 personas × 3 días = **48 L**"
  - "Más si hace calor (**puede duplicarse**), niños, lactancia o enfermos"
  - "Suma agua para las mascotas"
  - "**No raciones** el agua de beber: bebe lo que necesites y busca más"
---

# 💧 Cuánta agua guardar

## Regla rápida

**4 litros por persona y día**, para beber y un mínimo de higiene
(1 galón ≈ 3,8 L, cifra de Ready.gov, redondeada).

**Mínimo 3 días (72 horas)**, como recomienda la UE. Si tienes espacio, más. <!-- picto: none -->

### ¿Por qué 4 litros y no menos?

| Cifra | De quién | Qué cubre |
|---|---|---|
| **2,5–3 L** | OMS y Manual Esfera | Solo beber y comer, para **sobrevivir** (clima templado, en reposo) |
| 2–3 L | Algunos países europeos (p. ej. Suiza: 3 L) | Beber y cocinar, **sin** higiene |
| **~4 L** | Ready.gov (FEMA, EE. UU.) | Beber + **higiene básica** |
| 15 L | Manual Esfera | Mínimo humanitario con higiene y cocina, si llega suministro |

Usamos **4 L**: deja margen para calor, esfuerzo y lavarse las manos. <!-- picto: water -->
Si no tienes sitio para tanto, guarda **al menos 3 L por persona y día solo para beber**
y busca cómo [potabilizar](potabilizar.md) más.

## Calculadora

```calculator
id: agua-litros
inputs:
  - key: personas
    label: Personas
    default: 1
    min: 1
  - key: mascotas
    label: Mascotas
    default: 0
    min: 0
  - key: litros_mascota
    label: Litros por mascota y día
    default: 1
    min: 0
    step: 0.5
    hint: "Perro de 20 kg ≈ 1 L. Pregunta a tu veterinario."
  - key: dias
    label: Días
    default: 3
    min: 1
constants:
  litros_persona: 4
formula: (personas * litros_persona + mascotas * litros_mascota) * dias
output:
  key: litros
  label: Litros a guardar
  round: up
  unit: L
```

| Personas | Días | Litros |
|---|---|---|
| 1 | 3 | **12 L** |
| 2 | 3 | **24 L** |
| 4 | 3 | **48 L** |
| 4 | 7 | **112 L** |
| 4 + perro mediano | 3 | **51 L** |

## Pon más si…

- Hace mucho calor: **la necesidad puede duplicarse**. <!-- picto: hot -->
- Hay niños, madres lactantes o personas enfermas.

## Cómo guardarla

1. Mejor **agua embotellada** comercial, sin abrir.
2. Si llenas tú los envases: aptos para alimentos, limpios, bien cerrados. <!-- picto: none -->
3. Lugar **fresco, oscuro**, lejos de combustibles y productos químicos.
4. Agua envasada por ti: **cámbiala cada 6 meses**. La comercial, según su fecha.
5. Apunta la fecha en cada envase.

<!-- Verificado 17 nov 2026: Ready.gov (Water) dice "Never ration drinking water unless ordered to do so by authorities". Mascotas: AAHA 2024 (mantenimiento 60 ml/kg/día perro, 40 gato) y Merck Veterinary Manual (30 × kg + 70 ml/día): perro de 20 kg ≈ 0,7–1,2 L. -->

## ⚠️ No hagas

- No uses envases que hayan tenido lejía, químicos o combustible.
- No cuentes con el grifo: en un corte puede venir contaminada o no venir.
- No raciones el agua de beber (salvo que lo indiquen las autoridades): bebe
  lo que necesites hoy y busca más para mañana.

➕ Más información en Packs: *Appropedia*.
