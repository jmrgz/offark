---
id: mi_plan-puntos-encuentro
category: mi_plan
type: template
priority: P0
read_time: 4
title: Pontos de encontro
tags: [ponto de encontro, reunir, evacuação, família, mapa, editável]
review: sourced
sources:
  - FEMA / Ready.gov — Make a Plan (consultado em 2026)
  - FEMA / Ready.gov — Family Emergency Communication Plan (consultado em 2026)
---

# 📍 Pontos de encontro

Se vocês se separarem e não houver cobertura, **todos saberão para onde ir**. Eles ficam <!-- picto: none -->
salvos **criptografados neste celular**. Para guardar o ponto exato, escreva as
**coordenadas** em *Localização* (copie-as do GPS): assim ele aparece também no
mapa do OffArk.

| Ponto | Para quando | Como escolher |
|---|---|---|
| **Perto de casa** | Incêndio ou evacuar o prédio | A poucos metros, fácil de ver, fora do alcance da fumaça |
| **Fora do bairro** | Não dá para voltar para casa | Lugar conhecido por todos e acessível a pé |
| **Fora da cidade** | Evacuação da região | Casa de família ou amigos, em outra direção que não a do risco principal |

- Evite **áreas alagáveis**, leitos de rio, porões e a base de **prédios altos**
  ou fachadas que possam cair.
- Combinem **quanto tempo esperar** e o que fazer se alguém não chegar (deixar bilhete,
  avisar o contato fora da região).
- **Vão a pé pelo menos uma vez** com as crianças para que conheçam o caminho.
  Você pode [gravar a rota no mapa](../usar_offark/mapas-sin-conexion.md).

🧰 [Ver minhas coordenadas (GPS)](tool:gps) · [Abrir o mapa](tool:mapa) <!-- picto: map -->

```form
sections:
  - title: "Pontos de encontro"
    repeat: true
    fields:
      - { key: name, label: "Nome do ponto", type: text, hint: "Perto de casa, fora do bairro, fora da cidade…" }
      - { key: when, label: "Quando usar", type: text }
      - { key: place, label: "Descrição do lugar", type: textarea, hint: "O que se vê, onde esperar exatamente" }
      - { key: location, label: "Localização", type: location }
      - { key: route, label: "Como chegar (a pé)", type: textarea }
      - { key: wait_time, label: "Quanto esperar", type: text }
      - { key: if_missing, label: "Se alguém não chegar", type: textarea, hint: "Onde deixar um bilhete, quem avisar" }
      - { key: practiced, label: "Já fizemos o trajeto juntos", type: checkbox }
```

## ⚠️ Não faça

- Não escolha um lugar que só uma pessoa da casa conheça.
- Não volte a um prédio em chamas ou danificado para procurar alguém: avise os
  bombeiros ou os serviços de emergência, se estiverem disponíveis.
