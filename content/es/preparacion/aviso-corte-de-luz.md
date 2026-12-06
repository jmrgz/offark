---
id: preparacion-aviso-corte-de-luz
category: preparacion
type: checklist
priority: P0
read_time: 3
title: Antes de un corte de luz
tags: [aviso de corte, corte programado, apagón, luz, preparar, cargar, nevera]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages
  - CDC — Food Safety During a Power Outage
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130
card:
  - "**Carga** móviles, baterías externas y linternas"
  - "**Llena agua**: sin luz, la bomba del edificio puede parar"
  - "Congela botellas y **pon la nevera más fría**"
  - "Saca **efectivo** y llena el depósito"
  - "Aparatos médicos o medicinas en frío: **plan alternativo**"
  - "Descarga en OffArk **tu zona del mapa**"
---

# ⚡ Antes de un corte de luz

```decision
start: q1
nodes:
  q1: { ask: "¿Ya se ha ido la luz?", yes: now, no: soon }
  now:  { result: "Ve a lo urgente: qué hacer en un apagón.", guide: apagon }
  soon: { result: "Sigue con la lista de abajo y marca lo que hagas." }
```

Te han avisado de un corte (programado, por obras, por una tormenta…). <!-- picto: none -->
Marca lo que vayas haciendo: se guarda en el móvil.

## ¿Es un aviso de verdad?

- Las compañías avisan por carta, cartel en el portal o en su web. <!-- picto: none -->
  Compruébalo **en su web o en su teléfono oficial**, no en el enlace o el
  número del mensaje.
- Nadie de verdad te pide pagar ni dar datos para evitar un corte.

## Energía y luz

- [ ] Carga **móviles, baterías externas** y cualquier aparato a batería
- [ ] Linternas o lámparas **de pilas**, una por persona, y pilas de repuesto
- [ ] Radio de pilas o de dinamo, y sabe dónde está
- [ ] Si tienes generador: **solo fuera**, con combustible guardado lejos de casa <!-- picto: none -->

## Agua

- [ ] Llena botellas y ollas: en edificios con **bomba**, sin luz se corta el agua de los pisos altos
- [ ] Llena la bañera o cubos para el váter y para limpiar

## Comida y frío

- [ ] Pon la nevera y el congelador **al máximo de frío** unas horas antes
- [ ] Congela botellas de agua: mantienen el frío y luego se beben
- [ ] Ten comida que se coma **sin cocinar** para el tiempo del corte
- [ ] Si cocinas con fuego o camping gas: **solo fuera de casa**

## Salud

- [ ] Aparatos médicos eléctricos (oxígeno, respirador…): baterías cargadas y un sitio con luz adonde ir <!-- picto: doctor -->
- [ ] Medicinas que van en nevera: nevera portátil y bolsas de hielo
- [ ] Avisa a vecinos mayores o que viven solos <!-- picto: elderly -->

## Dinero, coche y casa

- [ ] Saca **efectivo** en billetes pequeños: datáfonos y cajeros pueden fallar
- [ ] Llena el **depósito** del coche: las gasolineras necesitan luz
- [ ] Aprende a abrir **a mano** la puerta del garaje, la persiana o la cancela eléctricas <!-- picto: none -->
- [ ] Ordenador y tele: guarda el trabajo y **desenchufa** antes del corte

## En el móvil

- [ ] Descarga en OffArk **tu zona del mapa**: [mapas sin conexión](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Apunta en papel los teléfonos importantes: [contactos de emergencia](../mi_plan/contactos-emergencia.md)

## ⚠️ No

- Usar ascensores cerca de la hora del corte.
- Encender generador, barbacoa o brasero **dentro** de casa o del garaje.

Cuando llegue el corte: [qué hacer en un apagón](../emergencia/apagon.md).
