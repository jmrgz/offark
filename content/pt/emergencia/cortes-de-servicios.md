---
id: emergencia-cortes-de-servicios
category: emergencia
type: decision
priority: P0
read_time: 1
title: Sem luz, água, internet ou pagamentos
tags: [corte, apagão, sem luz, sem água, sem internet, sem sinal, sem celular, banco, cartão, pix, caixa eletrônico, aviso de corte]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages, Water, Financial Preparedness
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130
---

# 🔌 Sem luz, água, internet ou pagamentos

Responda e eu levo você aos passos do seu caso: **se já aconteceu** ou **se
avisaram** que vai acontecer.

```decision
start: q1
nodes:
  q1: { ask: "O corte já começou?", yes: n1, no: s1 }
  n1: { ask: "A luz acabou?", yes: now_power, no: n2 }
  n2: { ask: "Falta água na torneira ou ela não é segura?", yes: now_water, no: n3 }
  n3: { ask: "Sem internet ou sem sinal no celular?", yes: now_net, no: now_pay }
  s1: { ask: "Avisaram de um corte de luz?", yes: soon_power, no: s2 }
  s2: { ask: "De um corte de água?", yes: soon_water, no: s3 }
  s3: { ask: "De uma queda da internet ou do celular?", yes: soon_net, no: soon_pay }
  now_power:  { result: "Apagão: o que fazer agora.", guide: apagon }
  now_water:  { result: "Falta de água: o que fazer agora.", guide: corte-de-agua }
  now_net:    { result: "Sem internet nem celular: o que fazer agora.", guide: sin-internet-ni-movil }
  now_pay:    { result: "Sem cartões, banco nem pagamentos pelo celular: o que fazer agora.", guide: sin-pagos-con-tarjeta }
  soon_power: { result: "Antes de um corte de luz: prepare-se.", guide: aviso-corte-de-luz }
  soon_water: { result: "Antes de um corte de água: prepare-se.", guide: aviso-corte-de-agua }
  soon_net:   { result: "Antes de uma queda da internet ou do celular: prepare-se.", guide: aviso-caida-de-internet }
  soon_pay:   { result: "Antes de uma queda dos pagamentos: prepare-se.", guide: aviso-caida-de-pagos }
```

## Já aconteceu

- [Apagão](apagon.md) <!-- picto: none -->
- [Falta de água](corte-de-agua.md) <!-- picto: none -->
- [Sem internet nem celular](sin-internet-ni-movil.md) <!-- picto: none -->
- [Sem cartões, banco nem pagamentos pelo celular](sin-pagos-con-tarjeta.md) <!-- picto: none -->

## Avisaram você

- [Antes de um corte de luz](../preparacion/aviso-corte-de-luz.md) <!-- picto: none -->
- [Antes de um corte de água](../preparacion/aviso-corte-de-agua.md) <!-- picto: none -->
- [Antes de uma queda da internet ou do celular](../preparacion/aviso-caida-de-internet.md) <!-- picto: none -->
- [Antes de uma queda dos pagamentos](../preparacion/aviso-caida-de-pagos.md) <!-- picto: none -->

Um corte costuma puxar outro: **sem luz**, em poucas horas podem falhar <!-- picto: none -->
a água dos prédios com bomba, as antenas de celular, os caixas eletrônicos e as
maquininhas de cartão. Veja também esses guias.
