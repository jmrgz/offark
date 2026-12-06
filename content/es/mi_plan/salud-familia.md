---
id: mi_plan-salud-familia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Salud de la familia
tags: [salud, medicación, alergias, grupo sanguíneo, médico, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consultado 2026)
  - FEMA / Ready.gov — Financial Preparedness, documentos médicos (consultado 2026)
usb:
  - zim: wikipedia_es_medicine_maxi
---

# 🩺 Salud de la familia

En una emergencia puede atenderte alguien que no te conoce, o puede que tu
médico no esté disponible. Esta ficha le dice **lo esencial en un minuto**.
Se guarda **cifrada en este móvil**.

- Copia la medicación y la dosis **exactamente como la pautó su médico**
  (mejor, a partir de la receta o el informe). Esta app no da dosis.
- Pon el **grupo sanguíneo solo si lo tienes en un informe**; si no, déjalo <!-- picto: none -->
  vacío.
- Guarda **copia de recetas e informes** con los documentos importantes.
- Actualízala **cada vez que cambie un tratamiento**.

```form
sections:
  - title: "Persona"
    repeat: true
    fields:
      - { key: name, label: "Nombre", type: text }
      - { key: birth_date, label: "Fecha de nacimiento", type: date }
      - { key: blood_type, label: "Grupo sanguíneo (si consta en un informe)", type: text }
      - { key: conditions, label: "Enfermedades crónicas o problemas de salud", type: textarea }
      - { key: meds, label: "Medicación y dosis (tal como la pautó su médico)", type: textarea, hint: "Nombre, dosis, cuándo se toma" }
      - { key: meds_cold, label: "Necesita medicación en frío (insulina…)", type: checkbox }
      - { key: allergies, label: "Alergias (medicamentos, alimentos, picaduras)", type: textarea }
      - { key: devices, label: "Aparatos o ayudas (gafas, audífono, silla, oxígeno…)", type: textarea }
      - { key: health_card, label: "Tarjeta sanitaria o seguro médico (número)", type: text }
      - { key: doctor, label: "Médico de cabecera o especialista", type: text }
      - { key: doctor_phone, label: "Teléfono del médico", type: phone }
      - { key: hospital, label: "Hospital de referencia", type: text }
      - { key: vaccines, label: "Vacunas (tétanos: fecha de la última dosis)", type: date }
      - { key: notes, label: "Otras notas para quien le atienda", type: textarea }
```

## ⚠️ No hagas

- No calcules ni cambies dosis por tu cuenta: apunta lo que dice la receta.
- No dejes la única copia en el móvil: lleva una en papel en la mochila.

➕ Más información en Packs: *Wikipedia (medicina)*.
