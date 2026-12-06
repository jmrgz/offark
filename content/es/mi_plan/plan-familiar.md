---
id: mi_plan-plan-familiar
category: mi_plan
type: template
priority: P0
read_time: 10
title: Plan familiar de emergencia
tags: [plan, familia, punto de encuentro, contacto, comunicación, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consultado 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (consultado 2026)
---

# 📋 Plan familiar de emergencia

Rellénalo **con todos los de casa**, en calma. Lo que escribas se guarda <!-- picto: none -->
**cifrado en este móvil** y no sale de él salvo que lo exportes.

- **Haz también una copia en papel** para cada mochila y cartera: el móvil <!-- picto: none -->
  puede quedarse sin batería.
- Elige **dos puntos de encuentro** (junto a casa y fuera del barrio) y uno <!-- picto: map -->
  **fuera de la ciudad**, lejos de zonas inundables o edificios altos.
- Elige un **contacto fuera de la zona**: suele ser más fácil llamar lejos que <!-- picto: phone -->
  dentro de la zona afectada. Todos le avisan de dónde están.
- **Primero mensajes cortos (SMS)**: entran cuando las llamadas no.
  Ejemplo: *"Estoy bien. En [lugar]."*
- **Sin ninguna cobertura**: añadíos ya como contactos en OffArk para
  pasaros mensajes por QR ([Mensajes sin red](../usar_offark/mensajes-sin-red.md)).
- **Practicadlo** (ir andando al punto de encuentro, probar los walkies) y
  **revisadlo una vez al año**.

Más detalle en *Contactos de emergencia*, *Salud de la familia* y <!-- picto: none -->
*Puntos de encuentro*.

```form
sections:
  - title: "Personas de la casa"
    repeat: true
    fields:
      - { key: name, label: "Nombre", type: text }
      - { key: phone, label: "Teléfono", type: phone }
      - { key: birth_date, label: "Fecha de nacimiento", type: date }
      - { key: health, label: "Enfermedades o necesidades (movilidad, audición…)", type: textarea }
      - { key: meds, label: "Medicación y dosis (tal como la pautó su médico)", type: textarea }
      - { key: allergies, label: "Alergias", type: textarea }
      - { key: place_name, label: "Colegio o trabajo", type: text }
      - { key: place_address, label: "Dirección del colegio o trabajo", type: text }
      - { key: place_phone, label: "Teléfono del colegio o trabajo", type: phone }
      - { key: pickup, label: "Quién le recoge si no se puede volver", type: text }
  - title: "Puntos de encuentro"
    fields:
      - { key: meet_near, label: "Junto a casa (incendio, evacuar el edificio)", type: text, hint: "Portal de enfrente, farola de la esquina…" }
      - { key: meet_near_loc, label: "Ubicación junto a casa", type: location }
      - { key: meet_far, label: "Fuera del barrio (no se puede volver a casa)", type: text, hint: "Biblioteca, plaza, casa de un familiar…" }
      - { key: meet_far_loc, label: "Ubicación fuera del barrio", type: location }
      - { key: meet_out, label: "Fuera de la ciudad (evacuación de la zona)", type: text }
      - { key: meet_out_loc, label: "Ubicación fuera de la ciudad", type: location }
  - title: "Contacto fuera de la zona"
    fields:
      - { key: ooa_name, label: "Nombre", type: text }
      - { key: ooa_phone, label: "Teléfono", type: phone }
      - { key: ooa_phone2, label: "Teléfono alternativo", type: phone }
      - { key: ooa_notes, label: "Notas (correo, otra forma de contacto)", type: textarea }
  - title: "Cómo nos comunicamos"
    fields:
      - { key: who_alerts, label: "Quién avisa a todos del punto de encuentro", type: text }
      - { key: emergency_number, label: "Número de emergencias local", type: phone, hint: "El de tu país" }
      - { key: walkie_main, label: "Walkie: canal principal y subcódigo", type: text }
      - { key: walkie_backup, label: "Walkie: canal de reserva", type: text }
      - { key: listen_times, label: "Horas de escucha", type: text, hint: "Por ejemplo, a cada hora en punto durante 5 minutos" }
      - { key: alerts_how, label: "Cómo recibimos avisos oficiales", type: text, hint: "Emisora de radio, app, SMS…" }
  - title: "Casa"
    fields:
      - { key: water_shutoff, label: "Llave de paso del agua", type: text }
      - { key: power_panel, label: "Cuadro eléctrico", type: text }
      - { key: gas_shutoff, label: "Llave del gas", type: text }
      - { key: extinguisher, label: "Extintor", type: text }
      - { key: go_bags, label: "Mochilas de salida", type: text }
      - { key: supplies, label: "Reserva de agua y comida", type: text }
      - { key: docs_copies, label: "Copia de documentos", type: text }
      - { key: spare_keys, label: "Llaves de repuesto (quién las tiene)", type: text }
  - title: "Mascotas"
    repeat: true
    fields:
      - { key: pet_name, label: "Nombre y especie", type: text }
      - { key: pet_chip, label: "Número de microchip", type: text }
      - { key: pet_vet, label: "Veterinario", type: text }
      - { key: pet_vet_phone, label: "Teléfono del veterinario", type: phone }
      - { key: pet_carer, label: "Quién se encarga", type: text }
      - { key: pet_shelter, label: "Alojamiento que admita animales", type: text }
  - title: "Seguros"
    repeat: true
    fields:
      - { key: ins_type, label: "Tipo (hogar, coche, salud, vida…)", type: text }
      - { key: ins_company, label: "Compañía", type: text }
      - { key: ins_policy, label: "Número de póliza", type: text }
      - { key: ins_phone, label: "Teléfono de siniestros", type: phone }
  - title: "Evacuación"
    fields:
      - { key: route_main, label: "Ruta principal para salir de la zona", type: textarea }
      - { key: route_alt, label: "Ruta alternativa", type: textarea }
      - { key: dest_1, label: "Destino 1 (familia, amigos, alojamiento)", type: text }
      - { key: dest_1_loc, label: "Ubicación del destino 1", type: location }
      - { key: dest_1_phone, label: "Teléfono del destino 1", type: phone }
      - { key: dest_2, label: "Destino 2", type: text }
      - { key: dest_2_loc, label: "Ubicación del destino 2", type: location }
      - { key: dest_2_phone, label: "Teléfono del destino 2", type: phone }
  - title: "Revisión"
    fields:
      - { key: reviewed_on, label: "Última revisión", type: date }
      - { key: practiced, label: "Lo hemos practicado este año", type: checkbox }
```

## ⚠️ No hagas

- No guardes el plan **solo en el móvil**: puede quedarse sin batería.
- No elijas puntos de encuentro en zonas inundables o junto a edificios altos.
- No lo hagas y lo olvides: **practicadlo** y revisadlo cada año.
