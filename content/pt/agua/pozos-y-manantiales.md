---
id: agua-pozos-y-manantiales
category: agua
type: guide
priority: P1
read_time: 4
title: "Poços e nascentes: proteger e desinfetar"
tags: [água, poço, nascente, fonte, desinfetar poço, enchente, cloração, calculadora]
review: cross-checked
sources:
  - CDC — How to Disinfect Wells After an Emergency (consultado em 2026)
  - "OMS — Guidelines for drinking-water quality, 4.ª ed. com adendos (2022): inspeção sanitária de poços e nascentes"
  - "Sphere Project — Manual Esfera (2018), Abastecimento de água e Saneamento: distâncias de latrinas"
  - EPA — What to Do After the Flood, private wells (consultado em 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Latrinas, lixo e animais a **30 m ou mais**, e **morro abaixo**"
  - "Poço: **mureta alta, tampa** e chão que escoe a água para fora"
  - "Um balde e uma corda **só para o poço**, sem tocar o chão"
  - "Mesmo que pareça limpa: **trate** a água de beber"
  - "Depois de enchente: **clore o poço** (1 L de água sanitária 5 % para 500 L) e espere 12 h"
  - "**Nunca** desça num poço: gases e desabamentos matam"
---

# 💧 Poços e nascentes: proteger e desinfetar

Um poço ou uma nascente podem dar água por **meses**. O que mais os <!-- picto: water -->
suja são as fezes (de pessoas e animais) que chegam com a chuva. Proteja-os
e **trate sempre a água de beber**: [Tornar a água potável](potabilizar.md).

## 1. Proteja a fonte

| O quê | Como |
|---|---|
| **Distância** | Latrinas, fossas, lixo, esterco e currais a **30 m ou mais**, e sempre **mais abaixo** que a fonte |
| **Animais** | Cerque com cerca ou galhos alguns metros em volta; que bebam num bebedouro separado |
| **Mureta** (poço) | Muro de pelo menos **50 cm** acima do chão e **tampa** que feche |
| **Chão em volta** | Laje, pedras ou argila compactada com caimento **para fora** e uma vala que afaste a água derramada |
| **Balde e corda** | Só para o poço; pendure-os, que **não toquem o chão**. Melhor ainda, uma bomba manual |
| **Nascente** | Pegue a água **onde ela brota**, com um cano ou canaleta limpos. Nada de latrinas nem gado na encosta **de cima** |

## 2. Uso diário

1. Lave as mãos antes de tirar água. <!-- picto: wash -->
2. Use recipientes limpos e com tampa para levá-la. <!-- picto: none -->
3. **Não lave roupa, nem a si mesmo, nem animais** junto à fonte: faça isso a <!-- picto: none -->
   30 m ou mais, com a água já retirada.
4. Olhe a água todo dia: se mudar de **cor, cheiro ou gosto**, trate-a como suspeita. <!-- picto: water -->

## 3. Desconfie se…

- O poço ou a nascente foi **inundado** ou entrou água de enxurrada. <!-- picto: flood -->
- Há **animais mortos**, fezes ou lixo perto ou dentro. <!-- picto: none -->
- Várias pessoas que bebem dela estão com **diarreia**. <!-- picto: diarrhoea -->

Então: não beba sem ferver ou clorar, e desinfete o poço (passo 4). <!-- picto: none -->

## 4. Desinfetar um poço (após enchente ou contaminação)

```calculator
id: pozo-lejia-litros
inputs:
  - key: d
    label: Diâmetro do poço (m)
    default: 1
    min: 0.05
    step: 0.05
  - key: h
    label: Altura da água dentro do poço (m)
    default: 3
    min: 0.1
    step: 0.1
    hint: "Da superfície da água até o fundo."
formula: d * d * h * 1.57
output:
  key: litros
  label: "Água sanitária 5–6 % sem perfume"
  unit: L
  decimals: 1
```

Equivale a **1 L de água sanitária para cada 500 L de água** do poço. <!-- picto: none -->

1. **Desligue a energia** da bomba, se houver. <!-- picto: none -->
2. Tire água (com a bomba ou com baldes) até sair **clara**. <!-- picto: none -->
3. Misture a água sanitária num balde com **10–20 L de água** e despeje no poço, <!-- picto: none -->
   longe de fios.
4. **Mexa**: devolva água ao poço com baldes (ou com uma mangueira a partir de uma torneira) <!-- picto: none -->
   e molhe bem as **paredes** do poço por 5–10 minutos.
5. Se o poço abastece a casa, abra cada torneira até **cheirar a cloro** e feche. <!-- picto: none -->
6. Espere **pelo menos 12 horas** sem usar a água. <!-- picto: time -->
7. Despeje a água com cloro em **terra sem plantas**, longe de rios, <!-- picto: none -->
   lagos e da fossa séptica, até que **não cheire mais** a cloro.
8. Continue **fervendo ou clorando** a água de beber. Se houver laboratório, faça uma <!-- picto: water -->
   análise depois de **7–10 dias**.

## ⚠️ Não faça

- **Nunca desça** num poço nem na casinha fechada da bomba: pode haver <!-- picto: danger -->
  gases sem cheiro que fazem desmaiar em segundos, e as paredes desabam.
- Não confie que a água do poço "sempre foi boa": depois de uma <!-- picto: none -->
  enchente, não é.
- Se a água puder ter **gasolina, diesel ou produtos químicos** (cheiro, brilho), nem <!-- picto: none -->
  ferver nem clorar resolve: não beba.
- Não cave latrinas nem enterre lixo ou animais morro acima da fonte.

Mais: [Encontrar água](encontrar-agua.md) · [Latrina de fossa e de vala](../higiene/letrina-de-pozo.md).

➕ Mais informações nos Pacotes: *Appropedia*.
