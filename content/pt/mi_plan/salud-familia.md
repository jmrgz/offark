---
id: mi_plan-salud-familia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Saúde da família
tags: [saúde, medicação, alergias, tipo sanguíneo, médico, editável]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consultado em 2026)
  - FEMA / Ready.gov — Financial Preparedness, documentos médicos (consultado em 2026)
usb:
  - zim: wikipedia_en_medicine_maxi
---

# 🩺 Saúde da família

Numa emergência, você pode ser atendido por alguém que não o conhece, ou seu
médico pode não estar disponível. Esta ficha dá a essa pessoa **o essencial em um
minuto**. Ela fica salva **criptografada neste celular**.

- Copie a medicação e a dose **exatamente como o médico prescreveu**
  (melhor ainda, a partir da receita ou do laudo). Este app não dá doses.
- Informe o **tipo sanguíneo só se você o tiver em um laudo**; se não, deixe <!-- picto: none -->
  em branco.
- Guarde **cópia de receitas e laudos** junto com os documentos importantes.
- Atualize-a **sempre que um tratamento mudar**.

```form
sections:
  - title: "Pessoa"
    repeat: true
    fields:
      - { key: name, label: "Nome", type: text }
      - { key: birth_date, label: "Data de nascimento", type: date }
      - { key: blood_type, label: "Tipo sanguíneo (se constar em um laudo)", type: text }
      - { key: conditions, label: "Doenças crônicas ou problemas de saúde", type: textarea }
      - { key: meds, label: "Medicação e doses (como prescrita pelo médico)", type: textarea, hint: "Nome, dose, quando tomar" }
      - { key: meds_cold, label: "Precisa de medicação refrigerada (insulina…)", type: checkbox }
      - { key: allergies, label: "Alergias (medicamentos, alimentos, picadas)", type: textarea }
      - { key: devices, label: "Aparelhos ou auxílios (óculos, aparelho auditivo, cadeira de rodas, oxigênio…)", type: textarea }
      - { key: health_card, label: "Cartão de saúde ou plano de saúde (número)", type: text }
      - { key: doctor, label: "Médico de família ou especialista", type: text }
      - { key: doctor_phone, label: "Telefone do médico", type: phone }
      - { key: hospital, label: "Hospital de referência", type: text }
      - { key: vaccines, label: "Vacinas (tétano: data da última dose)", type: date }
      - { key: notes, label: "Outras observações para quem for atender", type: textarea }
```

## ⚠️ Não faça

- Não calcule nem mude doses por conta própria: anote o que diz a receita.
- Não deixe a única cópia no celular: leve uma em papel na mochila.

➕ Mais informações nos Pacotes: *Wikipedia (medicina)*.
