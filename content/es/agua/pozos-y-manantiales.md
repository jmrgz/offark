---
id: agua-pozos-y-manantiales
category: agua
type: guide
priority: P1
read_time: 4
title: "Pozos y manantiales: proteger y desinfectar"
tags: [agua, pozo, manantial, fuente, desinfectar pozo, inundación, cloración, calculadora]
review: cross-checked
sources:
  - CDC — How to Disinfect Wells After an Emergency (consultado 2026)
  - "OMS — Guidelines for drinking-water quality, 4.ª ed. con addenda (2022): inspección sanitaria de pozos y manantiales"
  - "Sphere Project — Manual Esfera (2018), Abastecimiento de agua y Saneamiento: distancias a letrinas"
  - EPA — What to Do After the Flood, private wells (consultado 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Letrinas, basura y animales a **30 m o más**, y **cuesta abajo**"
  - "Pozo: **brocal alto, tapa** y suelo que vierta el agua hacia fuera"
  - "Un cubo y una cuerda **solo para el pozo**, sin tocar el suelo"
  - "Aunque parezca limpia: **potabiliza** el agua de beber"
  - "Tras inundación: **clora el pozo** (1 L de lejía 5 % por 500 L) y espera 12 h"
  - "**Nunca** bajes a un pozo: gases y derrumbes matan"
---

# 💧 Pozos y manantiales: proteger y desinfectar

Un pozo o un manantial pueden dar agua durante **meses**. Lo que más los <!-- picto: water -->
ensucia son las heces (de personas y animales) que llegan con la lluvia. Protégelos
y **trata siempre el agua de beber**: [Potabilizar agua](potabilizar.md).

## 1. Protege la fuente

| Qué | Cómo |
|---|---|
| **Distancia** | Letrinas, fosas, basura, estiércol y corrales a **30 m o más**, y siempre **más abajo** que la fuente |
| **Animales** | Cerca con valla o ramas unos metros alrededor; que beban de un abrevadero aparte |
| **Brocal** (pozo) | Muro de al menos **50 cm** sobre el suelo y **tapa** que se cierre |
| **Suelo alrededor** | Losa, piedras o arcilla apisonada con pendiente **hacia fuera** y una zanja que aleje el agua derramada |
| **Cubo y cuerda** | Solo para el pozo; cuélgalos, que **no toquen el suelo**. Mejor aún, una bomba de mano |
| **Manantial** | Coge el agua **donde brota**, con un tubo o canal limpio. Nada de letrinas ni ganado en la ladera de **arriba** |

## 2. Uso diario

1. Lávate las manos antes de sacar agua. <!-- picto: wash -->
2. Usa recipientes limpios y con tapa para llevarla. <!-- picto: none -->
3. **No laves ropa, ni a ti, ni a animales** junto a la fuente: hazlo a <!-- picto: none -->
   30 m o más, con el agua ya sacada.
4. Mira el agua cada día: si cambia de **color, olor o sabor**, trátala como sospechosa. <!-- picto: water -->

## 3. Sospecha si…

- El pozo o el manantial se ha **inundado** o le ha entrado agua de escorrentía. <!-- picto: flood -->
- Hay **animales muertos**, heces o basura cerca o dentro. <!-- picto: none -->
- Varias personas que beben de ella tienen **diarrea**. <!-- picto: diarrhoea -->

Entonces: no bebas sin hervir o clorar, y desinfecta el pozo (paso 4). <!-- picto: none -->

## 4. Desinfectar un pozo (tras inundación o contaminación)

```calculator
id: pozo-lejia-litros
inputs:
  - key: d
    label: Diámetro del pozo (m)
    default: 1
    min: 0.05
    step: 0.05
  - key: h
    label: Altura del agua dentro del pozo (m)
    default: 3
    min: 0.1
    step: 0.1
    hint: "Desde la superficie del agua hasta el fondo."
formula: d * d * h * 1.57
output:
  key: litros
  label: "Lejía 5–6 % sin perfume"
  unit: L
  decimals: 1
```

Equivale a **1 L de lejía por cada 500 L de agua** del pozo. <!-- picto: none -->

1. **Corta la corriente** de la bomba si la hay. <!-- picto: none -->
2. Saca agua (con la bomba o a cubos) hasta que salga **clara**. <!-- picto: none -->
3. Mezcla la lejía en un cubo con **10–20 L de agua** y viértela en el pozo, <!-- picto: none -->
   lejos de cables.
4. **Remueve**: devuelve agua al pozo a cubos (o con una manguera desde un grifo) <!-- picto: none -->
   y moja bien las **paredes** del pozo durante 5–10 minutos.
5. Si el pozo da agua a la casa, abre cada grifo hasta que **huela a cloro** y ciérralo. <!-- picto: none -->
6. Espera **al menos 12 horas** sin usar el agua. <!-- picto: time -->
7. Vacía el agua con cloro sobre **tierra sin plantas**, lejos de ríos, <!-- picto: none -->
   estanques y de la fosa séptica, hasta que **ya no huela** a cloro.
8. Sigue **hirviendo o clorando** el agua de beber. Si hay laboratorio, haz un <!-- picto: water -->
   análisis a los **7–10 días**.

## ⚠️ No

- **Nunca bajes** a un pozo ni a la caseta de la bomba cerrada: puede haber <!-- picto: danger -->
  gases sin olor que dejan sin sentido en segundos, y las paredes se derrumban.
- No te fíes de que el agua de pozo "siempre ha estado buena": tras una <!-- picto: none -->
  inundación, no lo está.
- Si el agua puede tener **gasolina, gasóleo o químicos** (olor, brillo), ni <!-- picto: none -->
  hervir ni clorar la arreglan: no la bebas.
- No caves letrinas ni entierres basura o animales cuesta arriba de la fuente.

Más: [Encontrar agua](encontrar-agua.md) · [Letrina de pozo y de zanja](../higiene/letrina-de-pozo.md).

➕ Más información en Packs: *Appropedia*.
