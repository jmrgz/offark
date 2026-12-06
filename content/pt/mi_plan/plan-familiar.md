---
id: mi_plan-plan-familiar
category: mi_plan
type: template
priority: P0
read_time: 10
title: Plano familiar de emergência
tags: [plano, família, ponto de encontro, contato, comunicação, editável]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consultado em 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (consultado em 2026)
---

# 📋 Plano familiar de emergência

Preencha **com todos da casa**, com calma. O que você escrever fica salvo <!-- picto: none -->
**criptografado neste celular** e não sai dele, a menos que você exporte.

- **Faça também uma cópia em papel** para cada mochila e carteira: o celular <!-- picto: none -->
  pode ficar sem bateria.
- Escolha **dois pontos de encontro** (perto de casa e fora do bairro) e um <!-- picto: map -->
  **fora da cidade**, longe de áreas alagáveis ou de prédios altos.
- Escolha um **contato fora da região**: costuma ser mais fácil ligar para longe do que <!-- picto: phone -->
  dentro da área afetada. Todos avisam a ele onde estão.
- **Primeiro mensagens curtas (SMS)**: elas passam quando as ligações não passam.
  Exemplo: *"Estou bem. Em [lugar]."*
- **Sem nenhuma cobertura**: adicionem-se agora como contatos no OffArk para
  trocar mensagens por QR ([Mensagens sem rede](../usar_offark/mensajes-sin-red.md)).
- **Pratiquem** (ir a pé até o ponto de encontro, testar os walkie-talkies) e
  **revisem uma vez por ano**.

Mais detalhes em *Contatos de emergência*, *Saúde da família* e <!-- picto: none -->
*Pontos de encontro*.

```form
sections:
  - title: "Pessoas da casa"
    repeat: true
    fields:
      - { key: name, label: "Nome", type: text }
      - { key: phone, label: "Telefone", type: phone }
      - { key: birth_date, label: "Data de nascimento", type: date }
      - { key: health, label: "Doenças ou necessidades (mobilidade, audição…)", type: textarea }
      - { key: meds, label: "Medicação e doses (como prescrita pelo médico)", type: textarea }
      - { key: allergies, label: "Alergias", type: textarea }
      - { key: place_name, label: "Escola ou trabalho", type: text }
      - { key: place_address, label: "Endereço da escola ou do trabalho", type: text }
      - { key: place_phone, label: "Telefone da escola ou do trabalho", type: phone }
      - { key: pickup, label: "Quem busca se não for possível voltar", type: text }
  - title: "Pontos de encontro"
    fields:
      - { key: meet_near, label: "Perto de casa (incêndio, evacuar o prédio)", type: text, hint: "Portão em frente, poste da esquina…" }
      - { key: meet_near_loc, label: "Localização perto de casa", type: location }
      - { key: meet_far, label: "Fora do bairro (não dá para voltar para casa)", type: text, hint: "Biblioteca, praça, casa de um familiar…" }
      - { key: meet_far_loc, label: "Localização fora do bairro", type: location }
      - { key: meet_out, label: "Fora da cidade (evacuação da região)", type: text }
      - { key: meet_out_loc, label: "Localização fora da cidade", type: location }
  - title: "Contato fora da região"
    fields:
      - { key: ooa_name, label: "Nome", type: text }
      - { key: ooa_phone, label: "Telefone", type: phone }
      - { key: ooa_phone2, label: "Telefone alternativo", type: phone }
      - { key: ooa_notes, label: "Observações (e-mail, outra forma de contato)", type: textarea }
  - title: "Como nos comunicamos"
    fields:
      - { key: who_alerts, label: "Quem avisa a todos sobre o ponto de encontro", type: text }
      - { key: emergency_number, label: "Número de emergência local", type: phone, hint: "O do seu país" }
      - { key: walkie_main, label: "Walkie-talkie: canal principal e subcódigo", type: text }
      - { key: walkie_backup, label: "Walkie-talkie: canal reserva", type: text }
      - { key: listen_times, label: "Horários de escuta", type: text, hint: "Por exemplo, toda hora cheia durante 5 minutos" }
      - { key: alerts_how, label: "Como recebemos avisos oficiais", type: text, hint: "Estação de rádio, app, SMS…" }
  - title: "Casa"
    fields:
      - { key: water_shutoff, label: "Registro de água", type: text }
      - { key: power_panel, label: "Quadro de luz", type: text }
      - { key: gas_shutoff, label: "Registro do gás", type: text }
      - { key: extinguisher, label: "Extintor", type: text }
      - { key: go_bags, label: "Mochilas de saída", type: text }
      - { key: supplies, label: "Reserva de água e comida", type: text }
      - { key: docs_copies, label: "Cópia de documentos", type: text }
      - { key: spare_keys, label: "Chaves reserva (quem tem)", type: text }
  - title: "Animais de estimação"
    repeat: true
    fields:
      - { key: pet_name, label: "Nome e espécie", type: text }
      - { key: pet_chip, label: "Número do microchip", type: text }
      - { key: pet_vet, label: "Veterinário", type: text }
      - { key: pet_vet_phone, label: "Telefone do veterinário", type: phone }
      - { key: pet_carer, label: "Quem cuida", type: text }
      - { key: pet_shelter, label: "Hospedagem que aceite animais", type: text }
  - title: "Seguros"
    repeat: true
    fields:
      - { key: ins_type, label: "Tipo (residencial, carro, saúde, vida…)", type: text }
      - { key: ins_company, label: "Seguradora", type: text }
      - { key: ins_policy, label: "Número da apólice", type: text }
      - { key: ins_phone, label: "Telefone de sinistros", type: phone }
  - title: "Evacuação"
    fields:
      - { key: route_main, label: "Rota principal para sair da região", type: textarea }
      - { key: route_alt, label: "Rota alternativa", type: textarea }
      - { key: dest_1, label: "Destino 1 (família, amigos, hospedagem)", type: text }
      - { key: dest_1_loc, label: "Localização do destino 1", type: location }
      - { key: dest_1_phone, label: "Telefone do destino 1", type: phone }
      - { key: dest_2, label: "Destino 2", type: text }
      - { key: dest_2_loc, label: "Localização do destino 2", type: location }
      - { key: dest_2_phone, label: "Telefone do destino 2", type: phone }
  - title: "Revisão"
    fields:
      - { key: reviewed_on, label: "Última revisão", type: date }
      - { key: practiced, label: "Praticamos este ano", type: checkbox }
```

## ⚠️ Não faça

- Não guarde o plano **só no celular**: ele pode ficar sem bateria.
- Não escolha pontos de encontro em áreas alagáveis ou perto de prédios altos.
- Não faça e esqueça: **pratiquem** e revisem todo ano.
