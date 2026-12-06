---
id: mi_plan-contactos-emergencia
category: mi_plan
type: template
priority: P0
read_time: 5
title: Contatos de emergência
tags: [contatos, telefones, emergências, agenda, editável]
review: sourced
sources:
  - FEMA / Ready.gov — Family Emergency Communication Plan (consultado em 2026)
  - FEMA / Ready.gov — Make a Plan (consultado em 2026)
---

# 📞 Contatos de emergência

Se o celular quebrar ou ficar sem bateria, **você saberia algum número de
cabeça?** Anote aqui os importantes. Eles ficam salvos **criptografados neste celular**.

- Inclua pelo menos um **contato fora da sua região**.
- Anote os **telefones fixos** da escola, do trabalho e dos serviços, não só celulares. <!-- picto: phone -->
- **Copie a lista em papel** e leve na carteira e na mochila.
- No celular, salve um contato chamado **"ICE"** (*In Case of Emergency*)
  para que os serviços de emergência saibam quem avisar.
- Anote abaixo o **número de emergência do seu país**.

```form
sections:
  - title: "Pessoas de contato"
    repeat: true
    fields:
      - { key: name, label: "Nome", type: text }
      - { key: relation, label: "Relação", type: text, hint: "Familiar, vizinho, amigo, colega…" }
      - { key: phone, label: "Telefone", type: phone }
      - { key: phone2, label: "Outro telefone", type: phone }
      - { key: out_of_area, label: "Mora fora da região", type: checkbox }
      - { key: notes, label: "Observações", type: textarea, hint: "Tem a chave da casa, do carro, sabe primeiros socorros…" }
  - title: "Serviços locais"
    fields:
      - { key: emergency_number, label: "Número de emergência", type: phone, hint: "O do seu país" }
      - { key: police, label: "Polícia local (fora de emergências)", type: phone }
      - { key: fire, label: "Bombeiros (fora de emergências)", type: phone }
      - { key: health_center, label: "Posto de saúde", type: phone }
      - { key: hospital, label: "Hospital mais próximo", type: text }
      - { key: hospital_phone, label: "Telefone do hospital", type: phone }
      - { key: poison_center, label: "Centro de informações toxicológicas", type: phone }
      - { key: pharmacy, label: "Farmácia", type: phone }
      - { key: vet, label: "Veterinário", type: phone }
      - { key: city_hall, label: "Prefeitura ou defesa civil", type: phone }
  - title: "Serviços e outros"
    fields:
      - { key: power_company, label: "Companhia de energia (falhas)", type: phone }
      - { key: gas_company, label: "Gás (emergências)", type: phone }
      - { key: water_company, label: "Água (falhas)", type: phone }
      - { key: insurance, label: "Seguro residencial (sinistros)", type: phone }
      - { key: bank_block, label: "Bloqueio de cartões", type: phone }
      - { key: landlord, label: "Proprietário ou síndico", type: phone }
      - { key: other, label: "Outros", type: textarea }
```

## ⚠️ Não faça

- Não confie só na agenda do celular: faça a cópia em papel.
- Não anote senhas nem PINs aqui.
