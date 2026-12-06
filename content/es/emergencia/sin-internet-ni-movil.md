---
id: emergencia-sin-internet-ni-movil
category: emergencia
type: guide
priority: P0
read_time: 3
title: Sin internet ni móvil
tags: [sin internet, sin cobertura, sin móvil, caída de la red, antenas, wifi, datos, sms, radio, comunicaciones]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Power Outages (comunicaciones)
  - Comisión Europea — Estrategia de la Unión de Preparación, JOIN(2025) 130
card:
  - "Mira qué falla: **wifi, datos o llamadas**; cada uno tiene salida distinta"
  - "**SMS** antes que llamadas: pasan con menos red"
  - "Ahorra batería: **modo avión** si no hay ninguna red"
  - "Infórmate por la **radio** de pilas o del coche"
  - "Cumple el **punto y la hora de encuentro** del plan familiar"
  - "Tarjetas y cajeros pueden fallar: usa **efectivo**"
---

# 📵 Sin internet ni móvil

```decision
start: q1
nodes:
  q1: { ask: "¿La red ya ha caído?", yes: now, no: soon }
  now:  { result: "Sigue con los pasos de abajo." }
  soon: { result: "Te han avisado: prepárate antes de que caiga.", guide: aviso-caida-de-internet }
```

## Ya

1. Mira **qué falla**: ¿no hay wifi, no hay datos o no hay ni llamadas? <!-- picto: none -->
   Si solo cae el wifi de casa, los datos del móvil pueden seguir.
2. Si hay **apagón**, el router no funciona: usa los datos del móvil. <!-- picto: none -->
   Las antenas aguantan unas horas con baterías y después pueden caer.
3. Para avisar a tu gente, **SMS cortos** mejor que llamadas: pasan con <!-- picto: none -->
   menos red y llegan cuando vuelve un momento.
4. Las **llamadas de emergencia** pueden entrar aunque tu compañía no tenga <!-- picto: none -->
   cobertura, si hay alguna antena cerca.

## Batería

- Sin ninguna red, el móvil gasta mucho buscándola: pon el **modo avión** <!-- picto: none -->
  y quítalo cada cierto tiempo para mirar si vuelve.
- Baja el brillo y cierra lo que no uses: [ahorrar batería](../fuego_energia/ahorrar-bateria.md).

## Informarse

- **Radio FM o AM** de pilas, de dinamo o la del coche: [escuchar la radio de emergencia](../senales/escuchar-radio-emergencia.md).
- Pregunta a vecinos y en el ayuntamiento, centros de salud o bomberos.
- **No difundas rumores**: pasa solo lo que venga de una fuente oficial.

## Encontrarse sin móvil

1. Si tenéis **punto y hora de encuentro**, cúmplelos: [puntos de encuentro](../mi_plan/puntos-encuentro.md).
2. Si sales de casa, deja una **nota en la puerta** o dentro: adónde vas y <!-- picto: none -->
   a qué hora vuelves.
3. Los teléfonos de tu familia, **apuntados en papel**: [contactos de emergencia](../mi_plan/contactos-emergencia.md).

## Lo que sigue funcionando en OffArk

- Las guías, el mapa con tus zonas y las herramientas: no necesitan internet. <!-- picto: map -->
- **Mensajes sin red** con móviles cercanos: [mensajes sin red](../usar_offark/mensajes-sin-red.md).

## Si dura días

- Tarjetas, Bizum y cajeros pueden fallar sin red: [sin tarjetas ni pagos con el móvil](sin-pagos-con-tarjeta.md). <!-- picto: none -->
- Organizaos entre vecinos: quién tiene radio, quién va a por noticias y cuándo.

## ⚠️ No

- Llamar una y otra vez: satura la poca red que queda y gasta batería.
- Creer mensajes que piden datos o dinero «para restablecer la línea»: <!-- picto: none -->
  [estafas tras desastres](../seguridad/estafas-tras-desastres.md).
