---
id: comida-raciones
category: comida
type: calculator
priority: P1
read_time: 3
title: Raciones
tags: [comida, raciones, calorías, kcal, calculadora, reserva, racionar]
review: sourced
sources:
  - "Proyecto Esfera — Manual Esfera, norma de seguridad alimentaria (2018): 2.100 kcal por persona y día"
  - "Global Food Security Cluster — Handbook: Humanitarian and technical standards (consultado 2026)"
  - FEMA / Cruz Roja Americana — Food and Water in an Emergency, FEMA 477 (2004)
  - "USDA — FoodData Central (kcal/100 g en crudo: arroz blanco 365, pasta seca 371, lentejas 352)"
usb:
  - zim: appropedia_en_all_maxi
  - zim: usda-2015_en
---

# 🍲 Raciones

## Regla rápida

**2.100 kcal por persona y día.** Es la cifra que usan las organizaciones <!-- picto: food -->
humanitarias (norma Esfera) para planificar en emergencias. Es una **media**:
niños pequeños necesitan menos; quien hace trabajo físico duro o pasa frío, más.

## Calculadora: calorías

```calculator
id: comida-kcal
inputs:
  - key: personas
    label: Personas
    default: 1
    min: 1
  - key: dias
    label: Días
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal por persona y día
    default: 2100
    min: 1000
    step: 100
    hint: "2.100 = media en emergencias (Esfera)."
formula: personas * dias * kcal_persona
output:
  key: kcal
  label: Calorías totales
  round: up
  unit: kcal
```

## Calculadora: comida seca

Equivalente en alimentos secos como arroz, pasta o legumbres <!-- picto: food -->
(**≈ 350 kcal por 100 g**, sin cocinar).

```calculator
id: comida-kg-seco
inputs:
  - key: personas
    label: Personas
    default: 1
    min: 1
  - key: dias
    label: Días
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal por persona y día
    default: 2100
    min: 1000
    step: 100
constants:
  kcal_por_kg: 3500
formula: ceil(personas * dias * kcal_persona / kcal_por_kg * 10) / 10
output:
  key: kg
  label: Kilos de comida seca
  unit: kg
  decimals: 1
```

| Personas | Días | kcal | Comida seca |
|---|---|---|---|
| 1 | 3 | 6.300 | **1,8 kg** |
| 2 | 3 | 12.600 | **3,6 kg** |
| 4 | 3 | 25.200 | **7,2 kg** |
| 4 | 14 | 117.600 | **33,6 kg** |

Es solo **energía**: combina cereales con legumbres, latas de pescado o carne, <!-- picto: none -->
aceite, frutos secos y fruta para tener proteínas y vitaminas.

<!-- Verificado 17 nov 2026 en USDA FoodData Central: arroz blanco crudo 365 (fdcId 169756), pasta seca 371 (169736), lentejas crudas 352 (172420) kcal/100 g. 350 es una media prudente. -->

## Si la comida se acaba

- Con **poca actividad**, una persona sana aguanta mucho tiempo con **la <!-- picto: food -->
  mitad** de lo que come normalmente.
- La comida **se puede racionar**; el **agua, no**.
- **No racionéis** a **niños ni embarazadas**.
- Haz al menos **una comida completa** al día.
- Con poca agua: **evita lo salado** y come latas con mucho líquido.

Despensa: ver [Despensa básica](despensa-basica.md). <!-- picto: none -->

## ⚠️ No

- No reduzcas la comida de quien hace trabajo físico (cargar, cavar, cuidar).
- No comas comida dudosa por no tirarla: ver
  [Conservar sin nevera](conservar-sin-nevera.md).

➕ Más información en Packs: *Appropedia* y *USDA*.
