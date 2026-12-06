---
id: preparacion-aviso-corte-de-agua
category: preparacion
type: checklist
priority: P0
read_time: 2
title: Antes de um corte de água
tags: [aviso de corte, corte programado, água, torneira, encher, preparar, aquecedor]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - CDC — Creating and Storing an Emergency Water Supply
card:
  - "**Encha** garrafas e panelas para beber e cozinhar"
  - "Banheira ou baldes para o **vaso sanitário** e a limpeza"
  - "Lave roupa e louça **antes** do corte"
  - "Aquecedor elétrico: **desligue** se ele for ficar vazio"
  - "Quando voltar, deixe **a água correr** até sair limpa"
---

# 🚰 Antes de um corte de água

```decision
start: q1
nodes:
  q1: { ask: "A água já foi cortada?", yes: now, no: soon }
  now:  { result: "Vá ao urgente: o que fazer na falta de água.", guide: corte-de-agua }
  soon: { result: "Siga a lista abaixo e marque o que fizer." }
```

Avisaram você de um corte de água. Marque o que for fazendo: fica salvo <!-- picto: none -->
no celular.

## É um aviso de verdade?

- Confirme no **site ou no telefone oficial** da sua companhia de água ou <!-- picto: none -->
  da prefeitura, não no link ou no número da mensagem.

## Água para beber e cozinhar

- [ ] Encha garrafas e panelas limpas com tampa: uns **4 litros por pessoa por dia** que durar o corte
- [ ] Compre água engarrafada se o corte for longo
- [ ] Água para os animais de estimação

Quanto é preciso: [quanta água guardar](../agua/cuanta-guardar.md).

## Água para todo o resto

- [ ] Encha a **banheira** ou baldes: para a descarga do vaso sanitário e para limpar
- [ ] Lave a roupa, a louça e tome banho **antes** do corte
- [ ] Tenha **álcool em gel** e lenços umedecidos para as mãos

## Casa

- [ ] Aquecedor ou boiler **elétrico**: desligue se ele puder ficar sem água
- [ ] Saiba onde fica o **registro geral** da sua casa

## Quando a água voltar

1. Abra uma torneira e deixe **a água correr** alguns minutos, até sair <!-- picto: none -->
   limpa e sem ar.
2. Se disserem que **não é segura**, não beba sem tratar: [tornar a água potável](../agua/potabilizar.md).
3. Volte a ligar o aquecedor quando ele tiver água.

Se o corte já começou: [o que fazer na falta de água](../emergencia/corte-de-agua.md).
