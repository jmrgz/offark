---
id: emergencia-sin-internet-ni-movil
category: emergencia
type: guide
priority: P0
read_time: 3
title: Sem internet nem celular
tags: [sem internet, sem sinal, sem celular, queda da rede, antenas, wi-fi, dados, sms, rádio, comunicações]
review: sourced
sources:
  - FCC — Tips for Communicating in an Emergency
  - FEMA / Ready.gov — Power Outages (comunicações)
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130
card:
  - "Veja o que falha: **wi-fi, dados ou chamadas**; cada um tem uma saída diferente"
  - "**SMS** antes de chamadas: passam com menos rede"
  - "Economize bateria: **modo avião** se não houver nenhuma rede"
  - "Informe-se pelo **rádio** a pilha ou do carro"
  - "Cumpra o **ponto e a hora de encontro** do plano familiar"
  - "Cartões e caixas eletrônicos podem falhar: use **dinheiro em espécie**"
---

# 📵 Sem internet nem celular

```decision
start: q1
nodes:
  q1: { ask: "A rede já caiu?", yes: now, no: soon }
  now:  { result: "Siga os passos abaixo." }
  soon: { result: "Avisaram você: prepare-se antes que caia.", guide: aviso-caida-de-internet }
```

## Agora

1. Veja **o que falha**: não tem wi-fi, não tem dados ou não tem nem chamadas? <!-- picto: none -->
   Se só cair o wi-fi de casa, os dados do celular podem continuar.
2. Se houver **apagão**, o roteador não funciona: use os dados do celular. <!-- picto: none -->
   As antenas aguentam algumas horas com baterias e depois podem cair.
3. Para avisar sua gente, **SMS curtos** são melhores que chamadas: passam com <!-- picto: none -->
   menos rede e chegam quando ela volta por um momento.
4. As **chamadas de emergência** podem entrar mesmo que sua operadora não tenha <!-- picto: none -->
   sinal, se houver alguma antena por perto.

## Bateria

- Sem nenhuma rede, o celular gasta muito procurando por ela: ative o **modo avião** <!-- picto: none -->
  e desative de vez em quando para ver se ela voltou.
- Baixe o brilho e feche o que não estiver usando: [economizar a bateria do celular](../fuego_energia/ahorrar-bateria.md).

## Informar-se

- **Rádio FM ou AM** a pilha, a dínamo ou o do carro: [ouvir o rádio em uma emergência](../senales/escuchar-radio-emergencia.md).
- Pergunte aos vizinhos e na prefeitura, nos postos de saúde ou aos bombeiros.
- **Não espalhe boatos**: passe adiante só o que vier de uma fonte oficial.

## Encontrar-se sem celular

1. Se vocês têm **ponto e hora de encontro**, cumpra-os: [pontos de encontro](../mi_plan/puntos-encuentro.md).
2. Se sair de casa, deixe um **bilhete na porta** ou dentro: para onde vai e <!-- picto: none -->
   a que horas volta.
3. Os telefones da sua família, **anotados em papel**: [contatos de emergência](../mi_plan/contactos-emergencia.md).

## O que continua funcionando no OffArk

- Os guias, o mapa com suas zonas e as ferramentas: não precisam de internet. <!-- picto: map -->
- **Mensagens sem rede** com celulares próximos: [mensagens sem rede](../usar_offark/mensajes-sin-red.md).

## Se durar dias

- Cartões, Pix ou pagamentos pelo celular e caixas eletrônicos podem falhar sem rede: [sem cartões nem pagamentos pelo celular](sin-pagos-con-tarjeta.md). <!-- picto: none -->
- Organizem-se entre vizinhos: quem tem rádio, quem vai buscar notícias e quando.

## ⚠️ Não faça

- Ligar várias e várias vezes: satura o pouco de rede que resta e gasta bateria.
- Acreditar em mensagens que pedem dados ou dinheiro «para restabelecer a linha»: <!-- picto: none -->
  [golpes após desastres](../seguridad/estafas-tras-desastres.md).
