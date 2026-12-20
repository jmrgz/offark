---
id: usar_offark-red-mesh
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Red entre móviles y avisos cercanos (OffArk)
tags: [OffArk, ayuda, red mesh, mesh, Bluetooth, mensajes, mula, avisos cercanos, tablón, avisos, segundo plano, notificación, batería, modo ahorro, usar la app, red entre móviles]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (consultado 2026): el alcance real depende del entorno y del aparato"
  - "OffArk — pantallas Red entre móviles y Avisos cercanos: textos de la propia app (2026)"
card:
  - "**Mensajes → Activar la red entre móviles**: los mensajes viajan solos por Bluetooth"
  - "Deja la **notificación fija**: sin ella Android para la red entre móviles"
  - "Quita la **restricción de batería** a OffArk (una vez)"
  - "**Avisos cercanos**: avisos públicos cerca; nada de tu casa ni tus alijos"
---

# 📶 Red entre móviles y avisos cercanos

Con la **red entre móviles** activada, tu móvil pasa mensajes a otros móviles con
OffArk que estén cerca (unos **10–30 m**), por **Bluetooth**, sin internet ni
cobertura. Cada mensaje **salta de bolsillo en bolsillo** hasta llegar a su
persona.

🧰 [Abrir Mensajes](tool:mensajes)

## 1. Activarla

1. Abre **Mensajes** (o la tarjeta **Mensajes · red entre móviles** de Inicio) → <!-- picto: none -->
   **Activar la red entre móviles**.
2. Da los permisos: **Dispositivos cercanos** (Bluetooth) y notificaciones.
   Los móviles antiguos piden la **ubicación**: solo sirve para encontrar
   móviles cerca, nunca para saber dónde estás.
3. Verás una **notificación fija**, "OffArk: red entre móviles activa". No la quites: es lo
   que deja que la red entre móviles funcione con la pantalla apagada.

## 2. Que el móvil no la cierre

Muchos móviles cierran las apps en segundo plano. Hazlo **una vez**:
**Ajustes de la red entre móviles → Batería: que el móvil no la cierre**. La app te dice
los pasos para tu marca (Samsung, Xiaomi, Huawei, Oppo…).

🧰 [Batería de la red entre móviles](tool:mensajes?v=mesh-battery) <!-- picto: battery -->

| Modo | Cómo funciona |
|---|---|
| **Normal** (recomendado) | Siempre escucha un poco. Encuentra móviles en segundos, también en el bolsillo |
| **Ahorro** | Escucha 10 segundos cada 5 minutos. Gasta menos; los mensajes tardan más |

Más trucos: [Ahorrar batería con OffArk](bateria-con-offark.md). <!-- picto: none -->

## 3. Enviar y seguir un mensaje

Escribe el mensaje → **Enviar de móvil en móvil**. Viaja solo cuando se acerca un
móvil con OffArk. Síguelo en **Enviados**:

| Icono | Significa |
|---|---|
| 📤 | Esperando a que lo lleve un móvil |
| 🤝 | **Lo lleva alguien**: se lo pasaste a otro móvil |
| 🔁 | **Está en unos N móviles** (cálculo aproximado) |
| ✅ | **Entregado**: lo abrió el destinatario. Los demás borran su copia |
| ⌛ | Caducado sin llegar |

Quien lleva tu mensaje **no puede leerlo** ni saber quién lo envía. Los <!-- picto: phone -->
**acuses** y el **contador de copias** se pueden apagar en **Ajustes de la red entre móviles**. Primero hay que ser contactos: [Mensajes sin red](mensajes-sin-red.md).

## 4. Avisos cercanos

**Herramientas → Avisos cercanos**: avisos **públicos** y cortos que saltan de móvil
en móvil (agua, comida, peligro, se busca, se necesita ayuda, ofrezco…).

🧰 [Abrir Avisos cercanos](tool:tablon)

- **Nuevo aviso**: hasta 280 caracteres. Dura unos días (2 por defecto, como
  mucho 7). El sitio va **aproximado (~100 m)**, exacto o sin sitio.
- Lo puede leer **cualquiera** con OffArk cerca y va **firmado**: tus
  contactos sabrán que eres tú.
- **Borrar mi aviso** manda una orden de borrado, pero puede que alguien ya
  lo haya leído. **Ocultar a este autor** quita sus avisos de tu móvil.

## ⚠️ No

- No publiques en los avisos cercanos **tu casa ni tus alijos**: es público.
- No cuentes con que llegue rápido: puede tardar horas o días. Pactad
  también un [punto de encuentro](../mi_plan/puntos-encuentro.md).
- No quites la notificación fija ni el permiso de Bluetooth si quieres
  recibir.
