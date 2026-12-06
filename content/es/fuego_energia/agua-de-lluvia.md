---
id: fuego_energia-agua-de-lluvia
category: fuego_energia
type: guide
priority: P2
read_time: 3
title: Recoger agua de lluvia
tags: [lluvia, agua, tejado, canalón, depósito, primer lavado, desviador, cloro]
review: cross-checked
sources:
  - "CDC — Collecting Rainwater and Your Health: An Overview (consultado 2026)"
  - Department of Health, Western Australia — Water tanks on your property (consultado 2026)
  - Texas Water Development Board — The Texas Manual on Rainwater Harvesting, 3.ª ed. (2005)
  - Texas Water Development Board — Rainwater Volumes from Roof Runoff (consultado 2026)
  - NSW Health (Australia) — Rainwater and bushfires (consultado 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# 🌧️ Recoger agua de lluvia

Un tejado recoge **mucha** agua: **1 mm de lluvia sobre 1 m² = 1 litro**. <!-- picto: none -->
Pero el agua de lluvia **no es potable** al recogerla: arrastra polvo,
excrementos de pájaros y restos del tejado. **Desinféctala siempre** antes de
beberla o cocinar con ella.

![Esquema: canalón, primer lavado y depósito](../../_assets/fuego_energia/agua-lluvia-primer-lavado.svg)

## 1. Qué tejado sirve

| ✅ Sirve | ❌ No recojas de |
|---|---|
| Teja, cemento, chapa galvanizada o lacada, policarbonato, pizarra | Madera **tratada** (creosota, sales de cobre), tela asfáltica o **pinturas con plomo** |
| | Zonas bajo una **chimenea** de leña o salidas de aire acondicionado o calentador |
| | Tejados o canalones con **plomo** (remates, soldaduras) |

Corta las ramas que cuelguen sobre el tejado y quita los posaderos de pájaros
(cables, antenas) si puedes.

## 2. Montar el sistema

1. **Limpia canalones** y bajantes de hojas antes de la temporada de lluvias.
2. Pon una **rejilla** o malla en la entrada del bajante (atrapa hojas).
3. Instala un **desviador de primer lavado** (ver esquema): un tubo vertical <!-- picto: none -->
   cerrado abajo que se llena con la primera agua, la más sucia. Cuando está
   lleno, el resto pasa al depósito. **Vacíalo** después de cada lluvia.
4. Depósito **opaco y tapado** (la luz cría algas), con **malla fina** contra
   mosquitos en la entrada y en el rebosadero.
5. Grifo de salida **unos centímetros por encima del fondo**: el lodo se queda <!-- picto: none -->
   abajo.

Si no tienes desviador: **deja correr los primeros minutos** de cada lluvia <!-- picto: none -->
fuera del depósito. Tras varios días secos, deja correr más.

## 3. Cuánta agua puedes recoger

```calculator
id: lluvia-litros
inputs:
  - key: m2
    label: Superficie del tejado (m², en planta)
    default: 20
    min: 1
    hint: "Mide el suelo que cubre, no la pendiente."
  - key: mm
    label: Lluvia (mm)
    default: 10
    min: 1
    hint: "Lluvia moderada de un día ≈ 5–20 mm."
constants:
  rendimiento: 0.8
formula: m2 * mm * rendimiento
output:
  key: litros
  label: Litros aprovechables
  round: down
  unit: L
```

Se pierde algo (~20 %) por salpicaduras, evaporación y primer lavado: es el <!-- picto: none -->
rendimiento del 80 % que usa la agencia del agua de Texas.

```calculator
id: lluvia-primer-lavado
inputs:
  - key: m2
    label: Superficie del tejado (m²)
    default: 20
    min: 1
  - key: l_m2
    label: Litros a desviar por m²
    default: 0.5
    min: 0.4
    step: 0.1
    hint: "0,4–0,8 L/m². Usa lo alto si el tejado está sucio."
formula: m2 * l_m2
output:
  key: litros
  label: Primer lavado a desviar
  round: up
  unit: L
```

## 4. Antes de beberla

1. Si está turbia, déjala **reposar** y fíltrala con un paño.
2. **Hierve** 1 minuto o usa **lejía apta** para agua de bebida: ver
   [Potabilizar agua](../agua/potabilizar.md).
3. Para todo el depósito, con lejía al **12,5 %** (cloro de piscina líquido,
   sin estabilizante): **40 ml por cada 1.000 L** de agua que haya dentro.
   Mezcla y espera **al menos 2 horas**.
4. Sin desinfectar, úsala solo para **lavar, cisterna del váter o regar** <!-- picto: none -->
   plantas que no se comen crudas.

## 5. Mantenimiento

| Cada… | Haz |
|---|---|
| Lluvia | Vaciar el desviador de primer lavado |
| Mes | Revisar mallas y tapa; nada de larvas de mosquito |
| Temporada | Limpiar canalones y rejillas |
| 2–3 años | Sacar el lodo del fondo |

## ⚠️ No

- Beber agua de lluvia **sin hervirla o desinfectarla**.
- Recoger después de un **incendio** cercano con ceniza en el tejado:
  desconecta la bajante y deja que la **primera lluvia** (o un lavado del
  tejado) se vaya al suelo. Si ya entró ceniza, vacía y limpia el depósito.
- Recoger de tejados con amianto **roto o lijado**.
- Usar cloro de piscina **estabilizado** (con cianurato) ni pastillas de
  piscina.
- **Meterte** dentro del depósito para limpiarlo: falta el aire.
- Conectar el depósito a las tuberías de agua de la red.

Más: [Almacenar agua](../agua/almacenar-agua.md) ·
[Cuánta agua guardar](../agua/cuanta-guardar.md) ·
[Filtro casero](../agua/filtro-casero.md).

➕ Más información en Packs: *Appropedia*.
