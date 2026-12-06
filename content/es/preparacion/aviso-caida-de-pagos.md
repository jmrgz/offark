---
id: preparacion-aviso-caida-de-pagos
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Antes de una caída de los pagos
tags: [aviso, banco, banca online, tarjeta, bizum, cajero, efectivo, pagos, preparar, dinero]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — fraudes por SMS y llamadas
card:
  - "**Efectivo** para unos días de compras básicas, en billetes pequeños"
  - "Paga **antes** lo urgente y llena el depósito"
  - "Medicinas y comida para **unos días**"
  - "En papel: teléfono de **bloqueo de tarjetas** del banco"
  - "Un aviso que pide claves o dinero es **una estafa**"
---

# 🏦 Antes de una caída de los pagos

```decision
start: q1
nodes:
  q1: { ask: "¿Los pagos ya han dejado de funcionar?", yes: now, no: soon }
  now:  { result: "Ve a lo urgente: qué hacer sin tarjetas ni pagos con el móvil.", guide: sin-pagos-con-tarjeta }
  soon: { result: "Sigue con la lista de abajo y marca lo que hagas." }
```

Te han avisado de que tarjetas, banca online o pagos con el móvil pueden <!-- picto: none -->
fallar (mantenimiento del banco, apagón previsto, caída de la red…).

## ¿Es un aviso de verdad?

- Compruébalo en la **app o la web de tu banco**, entrando tú, no desde el <!-- picto: none -->
  enlace del mensaje.
- Un aviso que te pide **claves, el PIN, un código o pasar tu dinero** a <!-- picto: none -->
  otra cuenta es una estafa: [estafas tras desastres](../seguridad/estafas-tras-desastres.md).

## Efectivo

- [ ] Saca **efectivo** para unos días de compras básicas
- [ ] En **billetes pequeños y monedas**
- [ ] Repártelo: una parte en casa y otra en la mochila de salida

Más en [trueque y efectivo](../comunidad/trueque-y-efectivo.md).

## Pagar antes

- [ ] Compra **medicinas** y la comida básica de unos días
- [ ] Llena el **depósito** del coche
- [ ] Paga antes lo urgente que solo se pueda pagar con tarjeta o por internet

## Datos en papel

- [ ] Teléfono de **bloqueo de tarjetas** de tu banco (del reverso de la tarjeta o de su web)
- [ ] Teléfono y dirección de tu **oficina**
- [ ] Nunca el PIN ni las claves en el mismo papel ni junto a la tarjeta

Cuando fallen los pagos: [qué hacer sin tarjetas ni pagos con el móvil](../emergencia/sin-pagos-con-tarjeta.md).
