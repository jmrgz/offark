---
id: preparacion-aviso-caida-de-internet
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Antes de una caída de internet o del móvil
tags: [aviso, caída de la red, sin internet, sin cobertura, móvil, preparar, mapas sin conexión, comunicaciones]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Make a Plan
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130
card:
  - "Descarga en OffArk **tu zona del mapa** y lo que vayas a leer"
  - "Teléfonos importantes **en papel**"
  - "Acordad **punto y hora de encuentro**"
  - "Ten a mano una **radio** de pilas"
  - "Saca **efectivo**: tarjetas y Bizum necesitan red"
  - "Carga móviles y **baterías externas**"
---

# 📶 Antes de una caída de internet o del móvil

```decision
start: q1
nodes:
  q1: { ask: "¿Ya no hay internet ni cobertura?", yes: now, no: soon }
  now:  { result: "Ve a lo urgente: qué hacer sin internet ni móvil.", guide: sin-internet-ni-movil }
  soon: { result: "Sigue con la lista de abajo y marca lo que hagas." }
```

Te han avisado de una caída de la red (obras, tormenta, apagón previsto…). <!-- picto: none -->
Lo que no tengas **antes** en el móvil o en papel no lo podrás buscar luego.

## Información sin conexión

- [ ] Descarga en OffArk **tu zona del mapa**: [mapas sin conexión](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Descarga los packs y las bibliotecas que quieras tener a mano
- [ ] Guarda en el móvil, o imprime, **recetas, informes médicos y documentos** importantes
- [ ] Apunta direcciones útiles: centro de salud, farmacia, ayuntamiento

## Hablar con los tuyos

- [ ] Teléfonos importantes **en papel**: [contactos de emergencia](../mi_plan/contactos-emergencia.md)
- [ ] Acordad un **punto y una hora de encuentro** si no os podéis llamar: [puntos de encuentro](../mi_plan/puntos-encuentro.md)
- [ ] Prepara los **mensajes sin red** de OffArk con los móviles de casa: [mensajes sin red](../usar_offark/mensajes-sin-red.md)

## Batería y radio

- [ ] Carga móviles y **baterías externas**
- [ ] Radio de pilas o de dinamo con pilas de repuesto: [escuchar la radio de emergencia](../senales/escuchar-radio-emergencia.md)

## Dinero

- [ ] Saca **efectivo** en billetes pequeños: datáfonos, Bizum y banca online necesitan red
- [ ] Paga antes lo urgente que solo se pueda pagar por internet

## Trabajo y estudios

- [ ] Descarga lo que vayas a necesitar y avisa de que puedes estar sin conexión

Cuando caiga la red: [qué hacer sin internet ni móvil](../emergencia/sin-internet-ni-movil.md).
