---
id: usar_offark-mensajes-sin-red
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Mensajes sin red (OffArk)
tags: [OffArk, ayuda, mensajes, QR, sin cobertura, Bluetooth, mesh, red mesh, mula, cifrado, Estoy bien, SOS, usar la app, red entre móviles]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (consultado 2026): el alcance real depende del entorno y del aparato"
  - "Reticulum / LXMF — formato de mensajes en papel (lxm://), especificación pública (consultado 2026)"
card:
  - "**Antes**: añadíos como contactos en persona (Mi QR de contacto)"
  - "Leed en voz alta el **código de comprobación**: debe coincidir"
  - "Sin red: **Escribir** → Crear QR → que le hagan una **foto**"
  - "Un mensaje para otro: **llévalo** y enséñale el QR"
---

# ✉️ Mensajes sin red

Sin cobertura ni internet, OffArk puede pasar mensajes **de móvil a móvil**. <!-- picto: phone -->
Van **cifrados**: solo los lee la persona a la que van dirigidos.

🧰 [Abrir Mensajes](tool:mensajes)

## 1. Antes: añadíos como contactos

Hacedlo **en persona**, ahora, con la familia y los vecinos.

1. **Herramientas → Mensajes → Mi QR de contacto**. Enséñaselo al otro.
2. El otro toca **Añadir contacto** y le hace una foto.
3. Leed en voz alta el **código de comprobación**: tiene que coincidir.
   Si no coincide, no lo guardes.
4. Repetidlo al revés.

## 2. Mensajes por QR

1. **Escribir**, o los botones rápidos **Estoy bien** y **SOS con posición**.
2. Elige el contacto → **Crear QR**. Sale un QR a pantalla completa. <!-- picto: none -->
3. La otra persona: **Mensajes → Foto de un QR** (o la cámara del móvil).
4. También puedes **Guardar imagen** o **Compartir como texto** y
   enseñarlo, imprimirlo o pasarlo como sea.

Si te llega un mensaje **para otra persona**, se queda en **Llevando para <!-- picto: none -->
otros**. No puedes leerlo. Enséñale el QR a quien va dirigido o a alguien
que vaya hacia allí: así el mensaje **salta de mano en mano**.

## 3. La red entre móviles automática

Con la **red entre móviles** activada, los móviles con OffArk se pasan los mensajes
**solos por Bluetooth**, sin red ni wifi. Al cruzarte con otro OffArk (a pocos
metros, unos 10–30 m según el sitio), los móviles se conectan unos segundos y
se pasan lo que le falta al otro. El mensaje va de bolsillo en bolsillo hasta
que alguien se cruza con su destinatario.

1. **Mensajes → Activar la red entre móviles** y da los permisos.
2. Al escribir, toca **Enviar de móvil en móvil** (o **Por QR (sin la red)**).
3. Síguelo en **Enviados**: 🤝 lo lleva alguien · 🔁 en unos N móviles · <!-- picto: phone -->
   ✅ entregado.

Cómo activarla, que el móvil no la cierre, la batería y los avisos cercanos: <!-- picto: none -->
[Red entre móviles y avisos cercanos](red-mesh.md).

**Privacidad:** quien lleva tu mensaje **no puede leerlo** ni saber quién lo <!-- picto: none -->
envía. Un aparato cercano solo puede notar que "hay un OffArk cerca". El
contador 🔁 no dice quién ni dónde.

Los QR siguen funcionando siempre como **plan B**.

## ⚠️ No

- No añadas un contacto si el código de comprobación **no coincide**.
- No cuentes con que llegue rápido: puede tardar horas o días. Pactad
  también un [punto de encuentro](../mi_plan/puntos-encuentro.md).
- No escribas datos que no quieras que lleguen a otros si te roban el móvil
  desbloqueado. Ponle un [PIN](proteger-mis-datos.md).

Ver también: [SOS y señales de socorro](../senales/sos-y-senales.md) · [Plan familiar](../mi_plan/plan-familiar.md)
