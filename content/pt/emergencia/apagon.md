---
id: emergencia-apagon
category: emergencia
type: guide
priority: P0
read_time: 2
title: Apagão
tags: [apagão, falta de luz, queda de energia, geladeira, gerador, monóxido]
review: cross-checked
sources:
  - Ready.gov — Power Outages
  - CDC — What to do during a power outage
  - USFA (FEMA) — Candle fire safety
card:
  - "**Lanternas ou luminárias a pilha**, não velas"
  - "**Desligue da tomada** os aparelhos; deixe uma lâmpada acesa para saber quando a luz volta"
  - "**Não abra** a geladeira (~4 h) nem o freezer cheio (~48 h)"
  - "Aparelhos médicos ou remédios refrigerados: **ative o plano alternativo**"
  - "Ouça o rádio a pilha ou do carro"
  - "Gerador e churrasqueira **só do lado de fora**: o monóxido não tem cheiro e mata"
---

# 🔦 Apagão

```decision
start: q1
nodes:
  q1: { ask: "A luz já acabou?", yes: now, no: soon }
  now:  { result: "Siga os passos abaixo." }
  soon: { result: "Avisaram você de um corte: prepare-se antes.", guide: aviso-corte-de-luz }
```

## Agora

1. Use **lanternas ou luminárias a pilha**, não velas.
2. **Desligue da tomada** aparelhos e eletrônicos: a luz pode voltar com um pico. <!-- picto: charge -->
   Deixe uma lâmpada acesa para saber quando ela volta.
3. **Não abra** a geladeira nem o freezer.
4. Se alguém depende de um **aparelho médico** elétrico ou de remédios <!-- picto: doctor -->
   refrigerados, ative já o plano alternativo dessa pessoa.
5. Ouça o rádio (a pilha ou do carro) para saber quanto tempo vai durar.

🧰 [Abrir a lanterna](tool:linterna)

## Comida refrigerada

| Aparelho (fechado) | Mantém o frio |
|---|---|
| Geladeira | ~**4 horas** |
| Freezer cheio | ~**48 horas** |

Jogue fora a comida que tenha ficado **acima de 4 °C por mais de 2 horas**. <!-- picto: none -->
Na dúvida, jogue fora.

## Calor, luz e cozinha sem risco

- Gerador **só ao ar livre**, a **6 m** ou mais de janelas, portas e <!-- picto: danger -->
  garagens.
- Fogareiros de camping e churrasqueiras: **só do lado de fora**.
- Se usar velas: em suporte estável, longe do que pega fogo, e **nunca** as
  deixe acesas ao sair do cômodo ou ao dormir.

## ⚠️ Nunca

- Aquecer a casa com o **forno ou as bocas do fogão a gás**.
- Gerador, churrasqueira ou braseiro **dentro** de casa, da garagem ou de varanda fechada:
  o **monóxido de carbono** não tem cheiro e mata.
- Tontura, dor de cabeça ou náusea em várias pessoas ao mesmo tempo → **saia para o
  ar livre** e leia [monóxido de carbono](../fuego_energia/monoxido-de-carbono.md).
