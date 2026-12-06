---
id: preparacion-aviso-corte-de-luz
category: preparacion
type: checklist
priority: P0
read_time: 3
title: Antes de um corte de luz
tags: [aviso de corte, corte programado, apagão, luz, preparar, carregar, geladeira]
review: sourced
sources:
  - FEMA / Ready.gov — Power Outages
  - CDC — Food Safety During a Power Outage
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130
card:
  - "**Carregue** celulares, baterias externas e lanternas"
  - "**Encha água**: sem luz, a bomba do prédio pode parar"
  - "Congele garrafas e **deixe a geladeira mais fria**"
  - "Saque **dinheiro em espécie** e encha o tanque"
  - "Aparelhos médicos ou remédios refrigerados: **plano alternativo**"
  - "Baixe no OffArk **sua zona do mapa**"
---

# ⚡ Antes de um corte de luz

```decision
start: q1
nodes:
  q1: { ask: "A luz já acabou?", yes: now, no: soon }
  now:  { result: "Vá ao urgente: o que fazer em um apagão.", guide: apagon }
  soon: { result: "Siga a lista abaixo e marque o que fizer." }
```

Avisaram você de um corte (programado, por obras, por uma tempestade…). <!-- picto: none -->
Marque o que for fazendo: fica salvo no celular.

## É um aviso de verdade?

- As companhias avisam por carta, cartaz na portaria ou no site delas. <!-- picto: none -->
  Confirme **no site ou no telefone oficial**, não no link ou no
  número da mensagem.
- Ninguém de verdade pede que você pague ou passe dados para evitar um corte.

## Energia e luz

- [ ] Carregue **celulares, baterias externas** e qualquer aparelho a bateria
- [ ] Lanternas ou luminárias **a pilha**, uma por pessoa, e pilhas de reserva
- [ ] Rádio a pilha ou a dínamo, e saiba onde ele está
- [ ] Se tiver gerador: **só do lado de fora**, com o combustível guardado longe de casa <!-- picto: none -->

## Água

- [ ] Encha garrafas e panelas: em prédios com **bomba**, sem luz a água dos andares altos é cortada
- [ ] Encha a banheira ou baldes para o vaso sanitário e para limpar

## Comida e frio

- [ ] Coloque a geladeira e o freezer **no frio máximo** algumas horas antes
- [ ] Congele garrafas de água: mantêm o frio e depois dá para beber
- [ ] Tenha comida que se coma **sem cozinhar** para o tempo do corte
- [ ] Se cozinhar com fogo ou fogareiro de camping: **só fora de casa**

## Saúde

- [ ] Aparelhos médicos elétricos (oxigênio, respirador…): baterias carregadas e um lugar com luz para onde ir <!-- picto: doctor -->
- [ ] Remédios que ficam na geladeira: caixa térmica e bolsas de gelo
- [ ] Avise vizinhos idosos ou que moram sozinhos <!-- picto: elderly -->

## Dinheiro, carro e casa

- [ ] Saque **dinheiro em espécie** em notas pequenas: maquininhas de cartão e caixas eletrônicos podem falhar
- [ ] Encha o **tanque** do carro: os postos de combustível precisam de luz
- [ ] Aprenda a abrir **manualmente** o portão da garagem, a persiana ou o portão elétrico <!-- picto: none -->
- [ ] Computador e TV: salve o trabalho e **desligue da tomada** antes do corte

## No celular

- [ ] Baixe no OffArk **sua zona do mapa**: [mapas sem conexão](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
- [ ] Anote em papel os telefones importantes: [contatos de emergência](../mi_plan/contactos-emergencia.md)

## ⚠️ Não faça

- Usar elevadores perto da hora do corte.
- Ligar gerador, churrasqueira ou braseiro **dentro** de casa ou da garagem.

Quando o corte chegar: [o que fazer em um apagão](../emergencia/apagon.md).
