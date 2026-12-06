---
id: emergencia-sin-pagos-con-tarjeta
category: emergencia
type: guide
priority: P1
read_time: 3
title: Sem cartões, banco nem pagamentos pelo celular
tags: [banco, internet banking, cartão, pix, caixa eletrônico, maquininha de cartão, dinheiro em espécie, pagamentos, queda do banco, dinheiro]
review: sourced
sources:
  - FEMA / Ready.gov — Financial Preparedness
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130
  - INCIBE / Oficina de Seguridad del Internauta — fraudes por SMS e chamadas
card:
  - "Pague com **dinheiro em espécie**; caixas eletrônicos e maquininhas podem falhar ao mesmo tempo"
  - "Primeiro **água, comida, remédios** e o que não pode esperar"
  - "Anote em papel **o que você paga e o que deve**"
  - "Seu banco **nunca** pede senhas nem o PIN por SMS ou ligação"
  - "Divida o dinheiro em espécie e **não o mostre**"
  - "Quando voltar: **confira as movimentações**"
---

# 💳 Sem cartões, banco nem pagamentos pelo celular

```decision
start: q1
nodes:
  q1: { ask: "Os pagamentos já pararam de funcionar?", yes: now, no: soon }
  now:  { result: "Siga os passos abaixo." }
  soon: { result: "Avisaram você: prepare-se antes.", guide: aviso-caida-de-pagos }
```

## Agora

1. Pague com **dinheiro em espécie**. Sem luz ou sem rede podem falhar ao mesmo tempo as <!-- picto: money -->
   maquininhas de cartão, os caixas eletrônicos, o internet banking e o Pix ou os pagamentos pelo celular.
2. Gaste primeiro com o que **não pode esperar**: água, comida, remédios e, <!-- picto: none -->
   se precisar, combustível.
3. Use **notas pequenas e moedas**: pode ser que ninguém tenha troco. <!-- picto: none -->
4. Se uma loja deixar você pagar mais tarde, **anotem** os dois em papel: <!-- picto: none -->
   o quê, quanto e a data.

## Se um caixa eletrônico funcionar

- Saque só o necessário para alguns dias e **não fique na fila à noite** nem sozinho.
- Cubra o teclado ao digitar o PIN.
- Se o caixa engolir o cartão ou não entregar o dinheiro, **anote** hora, lugar <!-- picto: none -->
  e valor para reclamar depois.

## Contas e pagamentos pendentes

- As contas em débito automático costumam ser cobradas **quando o sistema volta**: <!-- picto: none -->
  não as pague duas vezes por outro meio.
- Guarde notas fiscais e comprovantes: vão servir se houver cobranças em dobro.

## Cuidar do dinheiro

- **Divida** o dinheiro em espécie entre carteira, bolso e casa.
- Não o mostre nem diga quanto você tem.
- Sem dinheiro, troque ou compartilhe: [troca e dinheiro em espécie](../comunidad/trueque-y-efectivo.md).

## Quando voltar

1. Confira **as movimentações** das suas contas e cartões.
2. Se vir uma cobrança que não reconhece, ligue para o banco no número do **seu
   cartão ou do site dele**, nunca no que chegar por mensagem.

## ⚠️ Não faça

- Passar senhas, PIN ou códigos por SMS, ligação ou e-mail, mesmo que digam ser seu <!-- picto: none -->
  banco «para restabelecer o serviço»: é golpe. Mais em
  [golpes após desastres](../seguridad/estafas-tras-desastres.md).
- Levar todo o dinheiro em espécie junto nem guardar o PIN com o cartão.
