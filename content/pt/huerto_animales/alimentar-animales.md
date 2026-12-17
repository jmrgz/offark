---
id: huerto_animales-alimentar-animales
category: huerto_animales
type: calculator
priority: P2
read_time: 2
title: Alimentar animais sem ração
tags: [feno, ração, forragem, pasto, inverno, cabras, ovelhas, vacas, coelhos, calculadora, criação]
review: sourced
sources:
  - "University of Maine Cooperative Extension — Bulletin 2263, hay and forage for the winter (consultado em 2026)"
  - "NDSU Extension — Preventing Hay Fires Due to Excessive Moisture (consultado em 2026)"
  - "NDSU Extension — Properly curing hay is crucial for forage quality (consultado em 2026)"
  - "Merck Veterinary Manual — Bloat in Ruminants (consultado em 2026)"
  - "Merck Veterinary Manual — Grain Overload in Ruminants (consultado em 2026)"
  - "WHO — Mycotoxins (consultado em 2026)"
usb:
  - zim: offark_farm_en#files/pc-m0011-poultry.pdf
  - zim: offark_farm_en#files/pc-r0041-rabbits.pdf
  - zim: appropedia_en_all_maxi
---

# 🌾 Alimentar animais sem ração

Se não dá para comprar ração, seus animais dependem de **pasto no verão e feno no inverno** ou na seca. Calcule **antes** quanto vai precisar: se não der, é melhor ter menos animais do que vê-los passar fome. <!-- picto: none -->

## 1. Quem pode viver de quê

| Animal | Só com capim, folhas e feno |
|---|---|
| **Ovelha, cabra, vaca** | **Sim**. Com crias ou dando leite precisam de feno muito bom ou um pouco de grão |
| **Coelho** | **Quase**: feno sempre, mais folhas e raízes |
| **Galinha, pato** | **Não**: precisam de grão e proteína. Ciscando encontram uma parte |
| **Porco** | **Não**: precisa de grão, tubérculos e proteína |

## 2. Calculadora de feno

```calculator
id: heno-invierno
inputs:
  - key: animales
    label: Animais
    default: 4
    min: 1
  - key: peso
    label: Peso de cada um (kg)
    default: 60
    min: 1
    hint: "Ovelha ou cabra: 50–80. Vaca: 450–600."
  - key: dias
    label: Dias sem pasto
    default: 120
    min: 1
constants:
  parte_peso: 0.025
  materia_seca: 0.9
  perdidas: 1.15
formula: ceil(animales * peso * dias * parte_peso / materia_seca * perdidas)
output:
  key: heno
  label: Feno necessário
  unit: kg
```

A conta: cada animal come por dia **2,5 % do seu peso** em matéria seca, e 15 % se perde ao guardar e distribuir. Quatro ovelhas de 60 kg, 120 dias: uns **920 kg**. <!-- picto: none -->

## 3. Fazer feno à mão

1. Corte quando o capim começa a **soltar espigas**: depois tem mais talo e alimenta menos. <!-- picto: none -->
2. Escolha vários dias de **sol e um pouco de vento**. <!-- picto: none -->
3. Espalhe em camada fina e **vire** uma ou duas vezes por dia. <!-- picto: none -->
4. Está pronto quando estala e os talos quebram ao dobrar. Deve ter **menos de 20 % de umidade**. <!-- picto: none -->
5. Guarde sob telhado, afastado do chão com paus ou paletes. <!-- picto: none -->

## 4. ⚠️ Feno úmido pega fogo sozinho

- Guardado úmido, esquenta por dentro e pode **pegar fogo**, principalmente nas primeiras **6 semanas**. <!-- picto: none -->
- Enfie a mão ou um ferro no monte: se sair **muito quente** ou cheirar a caramelo ou fumaça, é perigoso. <!-- picto: none -->
- Acima de **65 °C**, confira com frequência. Com **80 °C** ou fumaça, **não mexa**: quando entra ar, ele queima. Afaste-se e avise. <!-- picto: none -->
- Não guarde encostado na casa nem onde os animais dormem. <!-- picto: none -->

## 5. Mudanças de comida, devagar

1. Mude a comida **aos poucos**, em uma ou duas semanas. <!-- picto: none -->
2. Antes de soltá-los em **trevo ou alfafa**, dê feno. O mais seguro é um pasto metade trevo e metade capim. <!-- picto: none -->
3. Guarde os grãos **trancados**: um exagero de trigo, cevada ou milho pode matar uma vaca, ovelha ou cabra. <!-- picto: none -->

## ⚠️ Não faça

- Dar feno ou grão com **mofo**: intoxica os animais, e algumas toxinas passam para o leite. <!-- picto: none -->
- Dar podas de **cercas-vivas e jardim**: teixo, espirradeira e rododendro matam. <!-- picto: none -->
- Dar aos porcos ou galinhas **restos com carne**. <!-- picto: none -->

Mais: [Ovelhas](ovejas-basico.md) · [Cabras](cabras-basico.md) · [Coelhos](conejos-basico.md) · [Trigo e outros cereais](trigo-y-cereales.md).

➕ Mais informações nos Pacotes: *Appropedia*.
