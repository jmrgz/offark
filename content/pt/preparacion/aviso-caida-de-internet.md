---
id: preparacion-aviso-caida-de-internet
category: preparacion
type: checklist
priority: P1
read_time: 3
title: Antes de uma queda da internet ou do celular
tags: [aviso, queda da rede, sem internet, sem sinal, celular, preparar, mapas sem conexão, comunicações]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Make a Plan
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130
card:
  - "Baixe no OffArk **sua zona do mapa** e o que for ler"
  - "Telefones importantes **em papel**"
  - "Combinem **ponto e hora de encontro**"
  - "Tenha à mão um **rádio** a pilha"
  - "Saque **dinheiro em espécie**: cartões e Pix precisam de rede"
  - "Carregue celulares e **baterias externas**"
---

# 📶 Antes de uma queda da internet ou do celular

```decision
start: q1
nodes:
  q1: { ask: "Já não tem internet nem sinal?", yes: now, no: soon }
  now:  { result: "Vá ao urgente: o que fazer sem internet nem celular.", guide: sin-internet-ni-movil }
  soon: { result: "Siga a lista abaixo e marque o que fizer." }
```

Avisaram você de uma queda da rede (obras, tempestade, apagão previsto…). <!-- picto: none -->
O que você não tiver **antes** no celular ou em papel não vai poder procurar depois.

## Informação sem conexão

- [ ] Baixe no OffArk **sua zona do mapa**: [mapas sem conexão](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Baixe os pacotes e as bibliotecas que quiser ter à mão
- [ ] Guarde no celular, ou imprima, **receitas, laudos médicos e documentos** importantes
- [ ] Anote endereços úteis: posto de saúde, farmácia, prefeitura

## Falar com os seus

- [ ] Telefones importantes **em papel**: [contatos de emergência](../mi_plan/contactos-emergencia.md)
- [ ] Combinem um **ponto e uma hora de encontro** caso não consigam se ligar: [pontos de encontro](../mi_plan/puntos-encuentro.md)
- [ ] Prepare as **mensagens sem rede** do OffArk com os celulares de casa: [mensagens sem rede](../usar_offark/mensajes-sin-red.md)

## Bateria e rádio

- [ ] Carregue celulares e **baterias externas**
- [ ] Rádio a pilha ou a dínamo com pilhas de reserva: [ouvir o rádio em uma emergência](../senales/escuchar-radio-emergencia.md)

## Dinheiro

- [ ] Saque **dinheiro em espécie** em notas pequenas: maquininhas de cartão, Pix ou pagamentos pelo celular e internet banking precisam de rede
- [ ] Pague antes o urgente que só se possa pagar pela internet

## Trabalho e estudos

- [ ] Baixe o que for precisar e avise que pode ficar sem conexão

Quando a rede cair: [o que fazer sem internet nem celular](../emergencia/sin-internet-ni-movil.md).
