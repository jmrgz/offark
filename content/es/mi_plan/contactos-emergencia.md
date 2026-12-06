---
id: mi_plan-contactos-emergencia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Contactos de emergencia
tags: [contactos, teléfonos, emergencias, agenda, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Family Emergency Communication Plan (consultado 2026)
  - FEMA / Ready.gov — Make a Plan (consultado 2026)
---

# 📞 Contactos de emergencia

Si el móvil se rompe o se queda sin batería, **¿sabrías algún número de
memoria?** Apunta aquí los importantes. Se guardan **cifrados en este móvil**.

- Incluye al menos un **contacto fuera de tu zona**.
- Apunta los **teléfonos fijos** de colegio, trabajo y servicios, no solo móviles. <!-- picto: phone -->
- **Copia la lista en papel** y llévala en la cartera y en la mochila.
- En el móvil, guarda un contacto llamado **"ICE"** (*In Case of Emergency*)
  para que los servicios de emergencia sepan a quién avisar.
- Apunta abajo el **número de emergencias de tu país**.

```form
sections:
  - title: "Personas de contacto"
    repeat: true
    fields:
      - { key: name, label: "Nombre", type: text }
      - { key: relation, label: "Relación", type: text, hint: "Familiar, vecino, amigo, compañero…" }
      - { key: phone, label: "Teléfono", type: phone }
      - { key: phone2, label: "Otro teléfono", type: phone }
      - { key: out_of_area, label: "Vive fuera de la zona", type: checkbox }
      - { key: notes, label: "Notas", type: textarea, hint: "Tiene llave de casa, coche, sabe primeros auxilios…" }
  - title: "Servicios locales"
    fields:
      - { key: emergency_number, label: "Número de emergencias", type: phone, hint: "El de tu país" }
      - { key: police, label: "Policía local (no urgencias)", type: phone }
      - { key: fire, label: "Bomberos (no urgencias)", type: phone }
      - { key: health_center, label: "Centro de salud", type: phone }
      - { key: hospital, label: "Hospital más cercano", type: text }
      - { key: hospital_phone, label: "Teléfono del hospital", type: phone }
      - { key: poison_center, label: "Información toxicológica", type: phone }
      - { key: pharmacy, label: "Farmacia", type: phone }
      - { key: vet, label: "Veterinario", type: phone }
      - { key: city_hall, label: "Ayuntamiento o protección civil", type: phone }
  - title: "Suministros y otros"
    fields:
      - { key: power_company, label: "Compañía eléctrica (averías)", type: phone }
      - { key: gas_company, label: "Gas (urgencias)", type: phone }
      - { key: water_company, label: "Agua (averías)", type: phone }
      - { key: insurance, label: "Seguro del hogar (siniestros)", type: phone }
      - { key: bank_block, label: "Bloqueo de tarjetas", type: phone }
      - { key: landlord, label: "Casero o administrador de la finca", type: phone }
      - { key: other, label: "Otros", type: textarea }
```

## ⚠️ No hagas

- No confíes solo en la agenda del móvil: haz la copia en papel.
- No apuntes contraseñas ni PIN aquí.
