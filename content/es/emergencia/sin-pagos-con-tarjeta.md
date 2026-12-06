---
id: emergencia-sin-pagos-con-tarjeta
category: emergencia
type: guide
priority: P1
read_time: 3
title: Sin tarjetas, banca ni pagos con el móvil
tags: [banco, banca online, tarjeta, bizum, cajero, datáfono, efectivo, pagos, caída del banco, dinero]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — fraudes por SMS y llamadas
card:
  - "Paga con **efectivo**; cajeros y datáfonos pueden fallar a la vez"
  - "Primero **agua, comida, medicinas** y lo que no puede esperar"
  - "Apunta en papel **lo que pagas y lo que debes**"
  - "Tu banco **nunca** te pide claves ni el PIN por SMS o llamada"
  - "Reparte el efectivo y **no lo enseñes**"
  - "Cuando vuelva: **revisa los movimientos**"
---

# 💳 Sin tarjetas, banca ni pagos con el móvil

```decision
start: q1
nodes:
  q1: { ask: "¿Los pagos ya han dejado de funcionar?", yes: now, no: soon }
  now:  { result: "Sigue con los pasos de abajo." }
  soon: { result: "Te han avisado: prepárate antes.", guide: aviso-caida-de-pagos }
```

## Ya

1. Paga con **efectivo**. Sin luz o sin red pueden fallar a la vez los <!-- picto: money -->
   datáfonos, los cajeros, la banca online y los pagos con el móvil.
2. Gasta primero en lo que **no puede esperar**: agua, comida, medicinas y, <!-- picto: none -->
   si lo necesitas, combustible.
3. Usa **billetes pequeños y monedas**: puede que nadie tenga cambio. <!-- picto: none -->
4. Si una tienda te deja pagar más tarde, **apúntalo** los dos en papel: <!-- picto: none -->
   qué, cuánto y fecha.

## Si un cajero funciona

- Saca lo justo para unos días y **no hagas cola de noche** ni a solas.
- Tapa el teclado al poner el PIN.
- Si el cajero se queda la tarjeta o no da el dinero, **anota** hora, sitio <!-- picto: none -->
  y cantidad para reclamar después.

## Recibos y pagos pendientes

- Los recibos domiciliados suelen cobrarse **cuando vuelve el sistema**: <!-- picto: none -->
  no los pagues dos veces por otra vía.
- Guarda tickets y justificantes: te servirán si hay cobros dobles.

## Cuidar el dinero

- **Reparte** el efectivo entre cartera, bolsillo y casa.
- No lo enseñes ni digas cuánto tienes.
- Sin dinero, cambia o comparte: [trueque y efectivo](../comunidad/trueque-y-efectivo.md).

## Cuando vuelva

1. Revisa **los movimientos** de tus cuentas y tarjetas.
2. Si ves un cargo que no reconoces, llama al banco al número de **tu
   tarjeta o de su web**, nunca al que te llegue en un mensaje.

## ⚠️ No

- Dar claves, PIN o códigos por SMS, llamada o correo, aunque digan ser tu <!-- picto: none -->
  banco «para restablecer el servicio»: es una estafa. Más en
  [estafas tras desastres](../seguridad/estafas-tras-desastres.md).
- Llevar todo el efectivo junto ni guardar el PIN con la tarjeta.
