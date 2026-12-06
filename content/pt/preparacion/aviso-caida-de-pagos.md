---
id: preparacion-aviso-caida-de-pagos
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Antes de uma queda dos pagamentos
tags: [aviso, banco, internet banking, cartão, pix, caixa eletrônico, dinheiro em espécie, pagamentos, preparar, dinheiro]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — fraudes por SMS e chamadas
card:
  - "**Dinheiro em espécie** para alguns dias de compras básicas, em notas pequenas"
  - "Pague **antes** o urgente e encha o tanque"
  - "Remédios e comida para **alguns dias**"
  - "Em papel: telefone de **bloqueio de cartões** do banco"
  - "Um aviso que pede senhas ou dinheiro é **golpe**"
---

# 🏦 Antes de uma queda dos pagamentos

```decision
start: q1
nodes:
  q1: { ask: "Os pagamentos já pararam de funcionar?", yes: now, no: soon }
  now:  { result: "Vá ao urgente: o que fazer sem cartões nem pagamentos pelo celular.", guide: sin-pagos-con-tarjeta }
  soon: { result: "Siga a lista abaixo e marque o que fizer." }
```

Avisaram você de que cartões, internet banking ou pagamentos pelo celular podem <!-- picto: none -->
falhar (manutenção do banco, apagão previsto, queda da rede…).

## É um aviso de verdade?

- Confirme no **app ou no site do seu banco**, entrando você mesmo, não pelo <!-- picto: none -->
  link da mensagem.
- Um aviso que pede **senhas, o PIN, um código ou que você transfira seu dinheiro** para <!-- picto: none -->
  outra conta é golpe: [golpes após desastres](../seguridad/estafas-tras-desastres.md).

## Dinheiro em espécie

- [ ] Saque **dinheiro em espécie** para alguns dias de compras básicas
- [ ] Em **notas pequenas e moedas**
- [ ] Divida: uma parte em casa e outra na mochila de saída

Mais em [troca e dinheiro em espécie](../comunidad/trueque-y-efectivo.md).

## Pagar antes

- [ ] Compre **remédios** e a comida básica de alguns dias
- [ ] Encha o **tanque** do carro
- [ ] Pague antes o urgente que só se possa pagar com cartão ou pela internet

## Dados em papel

- [ ] Telefone de **bloqueio de cartões** do seu banco (do verso do cartão ou do site dele)
- [ ] Telefone e endereço da sua **agência**
- [ ] Nunca o PIN nem as senhas no mesmo papel nem junto do cartão

Quando os pagamentos falharem: [o que fazer sem cartões nem pagamentos pelo celular](../emergencia/sin-pagos-con-tarjeta.md).
