---
id: huerto_animales-alimentar-animales
category: huerto_animales
type: calculator
priority: P2
read_time: 2
title: Alimentar animales sin pienso
tags: [heno, pienso, forraje, pasto, invierno, cabras, ovejas, vacas, conejos, calculadora, ganado]
review: sourced
sources:
  - "University of Maine Cooperative Extension — Bulletin 2263, hay and forage for the winter (consultado 2026)"
  - "NDSU Extension — Preventing Hay Fires Due to Excessive Moisture (consultado 2026)"
  - "NDSU Extension — Properly curing hay is crucial for forage quality (consultado 2026)"
  - "Merck Veterinary Manual — Bloat in Ruminants (consultado 2026)"
  - "Merck Veterinary Manual — Grain Overload in Ruminants (consultado 2026)"
  - "WHO — Mycotoxins (consultado 2026)"
usb:
  - zim: offark_campo_es#files/inta-cria-gallinas.pdf
  - zim: offark_campo_es#files/mapa-hd-1976-02-03-cabras.pdf
  - zim: offark_farm_en#files/pc-m0011-poultry.pdf
  - zim: offark_farm_en#files/pc-r0041-rabbits.pdf
  - zim: appropedia_en_all_maxi
---

# 🌾 Alimentar animales sin pienso

Si no se puede comprar pienso, tus animales dependen de **pasto en verano y heno en invierno**. Calcula **antes del invierno** cuánto necesitas: si no llega, es mejor tener menos animales que verlos pasar hambre. <!-- picto: none -->

## 1. Quién puede vivir de qué

| Animal | Solo con hierba, hojas y heno |
|---|---|
| **Oveja, cabra, vaca** | **Sí**. Con crías o dando leche necesitan heno muy bueno o algo de grano |
| **Conejo** | **Casi**: heno siempre, más hojas y raíces |
| **Gallina, pato** | **No**: necesitan grano y proteína. Escarbando encuentran una parte |
| **Cerdo** | **No**: necesita grano, tubérculos y proteína |

## 2. Calculadora de heno

```calculator
id: heno-invierno
inputs:
  - key: animales
    label: Animales
    default: 4
    min: 1
  - key: peso
    label: Peso de cada uno (kg)
    default: 60
    min: 1
    hint: "Oveja o cabra: 50–80. Vaca: 450–600."
  - key: dias
    label: Días sin pasto
    default: 120
    min: 1
constants:
  parte_peso: 0.025
  materia_seca: 0.9
  perdidas: 1.15
formula: ceil(animales * peso * dias * parte_peso / materia_seca * perdidas)
output:
  key: heno
  label: Heno necesario
  unit: kg
```

Cuenta: cada animal come al día un **2,5 % de su peso** en materia seca, y se pierde un 15 % al guardar y repartir. Cuatro ovejas de 60 kg, 120 días: unos **920 kg**. <!-- picto: none -->

## 3. Hacer heno a mano

1. Siega cuando la hierba empieza a **espigar**: después tiene más tallo y alimenta menos. <!-- picto: none -->
2. Elige varios días de **sol y algo de viento**. <!-- picto: none -->
3. Extiéndela en capa fina y **dale la vuelta** una o dos veces al día. <!-- picto: none -->
4. Está lista cuando cruje y los tallos se parten al doblarlos. Debe tener **menos del 20 % de humedad**. <!-- picto: none -->
5. Guárdala bajo techo, separada del suelo con palos o palés. <!-- picto: none -->

## 4. ⚠️ El heno húmedo arde solo

- Guardado húmedo se calienta por dentro y puede **incendiarse**, sobre todo en las primeras **6 semanas**. <!-- picto: none -->
- Mete la mano o un hierro en el montón: si sale **muy caliente** o huele a caramelo o a humo, es peligroso. <!-- picto: none -->
- Con más de **65 °C**, vigílalo a menudo. Con **80 °C** o humo, **no lo muevas**: al entrar aire arde. Aléjate y avisa. <!-- picto: none -->
- No lo guardes pegado a la casa ni donde duermen los animales. <!-- picto: none -->

## 5. Cambios de comida, despacio

1. Cambia de comida **poco a poco**, en una o dos semanas. <!-- picto: none -->
2. Antes de soltarlos en **trébol o alfalfa**, dales heno. Lo más seguro es un pasto mitad trébol y mitad hierba. <!-- picto: none -->
3. Guarda el grano **bajo llave**: un atracón de trigo, cebada o maíz puede matar a una vaca, oveja o cabra. <!-- picto: none -->

## ⚠️ No

- Dar heno o grano con **moho**: intoxica a los animales, y algunas toxinas pasan a la leche. <!-- picto: none -->
- Dar recortes de **setos y jardín**: tejo, adelfa y rododendro matan. <!-- picto: none -->
- Echar a los cerdos o gallinas **sobras con carne**. <!-- picto: none -->

Más: [Ovejas](ovejas-basico.md) · [Cabras](cabras-basico.md) · [Conejos](conejos-basico.md) · [Trigo y otros cereales](trigo-y-cereales.md).

➕ Más información en Packs: *Appropedia*.
