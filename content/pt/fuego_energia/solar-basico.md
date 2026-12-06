---
id: fuego_energia-solar-basico
category: fuego_energia
type: calculator
priority: P2
read_time: 4
title: Instalação solar pequena de 12 V
tags: [solar, placa, painel, bateria, 12 V, controlador de carga, Wh, Ah, calculadora, autonomia]
review: sourced
sources:
  - Penn State, AE 868 Commercial Solar Electric Systems — Stand-alone system sizing (acessado em 2026)
  - "NREL — PVWatts Version 5 Manual (2014): perdas do sistema por padrão 14 %"
  - Morningstar Corp. — Basic System Sizing Design Concepts (2022)
  - Comissão Europeia, JRC — PVGIS 5.2, irradiação mensal 2015–2020 (acessado em 2026)
  - Victron Energy — Wiring Unlimited e fichas de baterias LiFePO4 12,8 V Smart (acessado em 2026)
  - Renogy — Connecting the battery before solar panels (acessado em 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# ☀️ Instalação solar pequena de 12 V

Uma placa, um **controlador de carga**, uma bateria e aparelhos de 12 V (luzes LED, <!-- picto: solar_panel -->
rádio, carregador USB). Para ter um pouco de luz e carregar celulares sem rede.

![Esquema: placa, controlador, bateria e consumos](../../_assets/fuego_energia/solar-12v.svg)

## 1. Calcule o que você gasta por dia (Wh)

**Watts × horas de uso = Wh.** Os watts estão na etiqueta. <!-- picto: none -->

| Aparelho | Exemplo | Wh/dia |
|---|---|---|
| Carga de um celular | Bateria de 4.000 mAh (≈ 15 Wh) | **~15–20** |
| Lâmpada LED 12 V de 5 W | 4 horas | **20** |
| Rádio de 2 W | 3 horas | **6** |
| Notebook de 50 W | 2 horas | **100** |

Some tudo. Exemplo: 2 celulares + 2 luzes 4 h + rádio ≈ **90 Wh/dia**. <!-- picto: none -->

## 2. Calculadora: placa

```calculator
id: solar-panel-w
inputs:
  - key: wh
    label: Consumo (Wh por dia)
    default: 90
    min: 1
  - key: hsp
    label: Horas de sol pleno
    default: 2.5
    min: 0.5
    step: 0.5
    hint: "Do pior mês, não horas de luz. Inverno: muito poucas."
constants:
  rendimiento: 0.7
formula: wh / (hsp * rendimiento)
output:
  key: w
  label: Placa necessária
  round: up
  unit: W
```

**Horas de sol pleno** = horas equivalentes a sol forte. Um dia de inverno <!-- picto: none -->
com 9 h de luz pode dar só **1–3**. Calcule com o **pior mês** em que você for
usá-la.

| Lugar (placa inclinada como a latitude) | Dezembro | Junho |
|---|---|---|
| Sevilha | ~4,5 | ~7 |
| Madri | ~4 | ~7 |
| A Corunha | ~2,7 | ~5 |
| Berlim | ~1,4 | ~5 |

São **médias**: há semanas nubladas bem piores. Por isso a calculadora
parte de 2,5.

O **0,7** do cálculo junta as perdas da instalação (~14 %) e o que <!-- picto: none -->
se perde ao carregar e descarregar a bateria (~20 % no chumbo).

## 3. Calculadora: bateria

```calculator
id: solar-bateria-ah
inputs:
  - key: wh
    label: Consumo (Wh por dia)
    default: 90
    min: 1
  - key: dias
    label: Dias sem sol que deve aguentar
    default: 3
    min: 1
    hint: "3–5 dias é o habitual."
  - key: dod
    label: Descarga máxima (%)
    default: 50
    min: 20
    max: 90
    step: 10
    hint: "Chumbo-ácido ou AGM: 50. Lítio LiFePO4: 80."
constants:
  voltios: 12
formula: wh * dias / (voltios * dod / 100)
output:
  key: ah
  label: Bateria de 12 V
  round: up
  unit: Ah
```

| Consumo | Placa (2,5 h de sol) | Bateria chumbo, 3 dias |
|---|---|---|
| 50 Wh | ~29 W | ~25 Ah |
| 90 Wh | ~52 W | ~45 Ah |
| 200 Wh | ~115 W | ~100 Ah |

A descarga máxima (50 % chumbo, 80 % lítio) é o que recomendam os <!-- picto: none -->
fabricantes: descarregar menos prolonga a vida da bateria.

## 4. Montagem

1. Placa **voltada para o sul** (no hemisfério norte; para o norte no sul), <!-- picto: solar_panel -->
   inclinada mais ou menos **como a sua latitude**, **sem nenhuma sombra**.
2. **Sempre** um **controlador de carga** entre a placa e a bateria. Conecte
   **primeiro a bateria** ao controlador, depois a placa.
3. Um **fusível** no cabo positivo, **o mais perto possível** da bateria.
4. Cabos **curtos e grossos**: a 12 V, o cabo fino esquenta e perde
   muita energia.
5. Bateria de chumbo: em lugar **ventilado** (solta hidrogênio ao carregar) e <!-- picto: none -->
   **fora da moradia** se puder.

Para desmontar, ao contrário: **primeiro a placa**, depois a bateria. Se o manual
do seu controlador disser outra coisa, vale o manual.

## ⚠️ Não faça

- Conectar a placa **diretamente** à bateria sem controlador.
- Fazer **curto-circuito** nos bornes: uma bateria de carro derrete uma chave
  e queima.
- Descarregar totalmente uma bateria de chumbo: ela estraga em poucos ciclos.
- Carregar baterias de lítio **abaixo de 0 °C** (algumas, abaixo de
  5 °C: veja a ficha) nem se estiverem inchadas.
- Fumar ou fazer faíscas perto de baterias de chumbo carregando.

Mais: [Baterias e solar](baterias-y-solar.md) ·
[Carregar o celular sem rede](cargar-movil-sin-red.md) ·
[Economizar bateria](ahorrar-bateria.md).

➕ Mais informações nos Pacotes: *Appropedia*.
