---
id: mi_plan-salud-familia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Family health
tags: [health, medication, allergies, blood type, doctor, editable]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (accessed 2026)
  - FEMA / Ready.gov — Financial Preparedness, medical documents (accessed 2026)
usb:
  - zim: wikipedia_en_medicine_maxi
---

# 🩺 Family health

In an emergency you may be treated by someone who doesn't know you, or your
own doctor may not be available. This sheet tells them **the essentials in
one minute**. It is stored **encrypted on this phone**.

- Copy medication and dose **exactly as prescribed by their doctor**
  (ideally from the prescription or medical report). This app gives no doses.
- Enter the **blood type only if it's on a medical report**; otherwise leave <!-- picto: none -->
  it blank.
- Keep **copies of prescriptions and reports** with your important documents.
- Update it **whenever a treatment changes**.

```form
sections:
  - title: "Person"
    repeat: true
    fields:
      - { key: name, label: "Name", type: text }
      - { key: birth_date, label: "Date of birth", type: date }
      - { key: blood_type, label: "Blood type (if on a medical report)", type: text }
      - { key: conditions, label: "Chronic conditions or health problems", type: textarea }
      - { key: meds, label: "Medication and dose (as prescribed by their doctor)", type: textarea, hint: "Name, dose, when it's taken" }
      - { key: meds_cold, label: "Needs refrigerated medication (insulin…)", type: checkbox }
      - { key: allergies, label: "Allergies (medicines, food, stings)", type: textarea }
      - { key: devices, label: "Aids and devices (glasses, hearing aid, wheelchair, oxygen…)", type: textarea }
      - { key: health_card, label: "Health card or insurance (number)", type: text }
      - { key: doctor, label: "GP or specialist", type: text }
      - { key: doctor_phone, label: "Doctor's phone", type: phone }
      - { key: hospital, label: "Usual hospital", type: text }
      - { key: vaccines, label: "Vaccines (tetanus: date of last dose)", type: date }
      - { key: notes, label: "Other notes for whoever treats them", type: textarea }
```

## ⚠️ Don't

- Don't work out or change doses yourself: write down what the prescription says.
- Don't keep the only copy on your phone: carry a paper one in the go-bag.

➕ More in Packs: *Wikipedia (medicine)*.
