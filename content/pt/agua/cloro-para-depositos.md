---
id: agua-cloro-para-depositos
category: agua
type: guide
priority: P1
read_time: 3
title: Água sanitária para galões, tambores e caixas d'água
tags: [água, água sanitária, cloro, caixa d'água, tambor, galão, dose, hipoclorito, calculadora]
review: cross-checked
sources:
  - CDC — Making Water Safe in an Emergency, tabela de água sanitária 5–9 % (consultado em 2026)
  - EPA — Emergency Disinfection of Drinking Water (consultado em 2026)
  - CDC — Creating and Storing an Emergency Water Supply, desinfetar recipientes (consultado em 2026)
card:
  - "Água sanitária **sem perfume nem detergente**, de preferência própria para água de beber"
  - "5–6 %: **2,5 ml para 20 L** · **25 ml para tambor de 200 L**"
  - "Água turva, colorida ou muito fria: **o dobro**"
  - "Mexa e espere **30 min**: deve cheirar um pouco a cloro"
  - "Não cheira: repita a dose e espere mais **15 min**"
  - "Recipientes: 1 colher de chá de água sanitária em 1 L de água, agite e esvazie"
---

# 💧 Água sanitária para galões, tambores e caixas d'água

Para tratar **muita água de uma vez**: um galão de 20 L, um tambor ou a <!-- picto: water -->
caixa d'água da casa. Para um copo ou uma garrafa, veja [Tornar a água potável](potabilizar.md).

## 1. Qual água sanitária

- **Sem perfume, sem detergente** e nada de "com alvejante" nem "gel": só hipoclorito <!-- picto: none -->
  de sódio. Melhor se o rótulo disser **própria para desinfecção de água de beber**.
- Veja a **%** no rótulo (ou "g/L de cloro ativo": 50 g/L ≈ 5 %). <!-- picto: none -->
- A água sanitária **perde força** com os meses e com o calor. Se for velha, confie <!-- picto: none -->
  no cheiro (passo 3).

## 2. Quanto

| Água | Água sanitária 5–6 % | Água sanitária ~8 % |
|---|---|---|
| 1 L | 2 gotas | 2 gotas |
| 5 L | 0,6 ml (≈ 12 gotas) | 0,45 ml (≈ 9 gotas) |
| 10 L | 1,3 ml (≈ 25 gotas) | 0,9 ml (≈ 18 gotas) |
| 20 L (galão) | **2,5 ml** (½ colher de chá) | 1,8 ml |
| 100 L | 13 ml (≈ 1 colher de sopa) | 9 ml |
| 200 L (tambor) | **25 ml** | 18 ml |
| 1.000 L (caixa d'água) | **130 ml** (≈ ½ copo) | 90 ml |

**Água turva, colorida ou muito fria: coloque o dobro.** Se estiver turva, deixe <!-- picto: none -->
descansar e coe antes.

```calculator
id: lejia-deposito-ml
inputs:
  - key: litros
    label: Água a tratar (L)
    default: 20
    min: 1
  - key: pct
    label: Água sanitária (% do rótulo)
    default: 5
    min: 1
    max: 15
    step: 0.5
  - key: turbia
    label: "Água clara = 1 · turva ou fria = 2"
    default: 1
    min: 1
    max: 2
formula: litros * 0.7 / pct * turbia
output:
  key: ml
  label: Água sanitária a adicionar
  unit: ml
  decimals: 1
```

## 3. Como

1. Coloque a água sanitária e **mexa** bem (ou agite o galão fechado). <!-- picto: none -->
2. Espere **30 minutos** tampado. <!-- picto: time -->
3. Cheire: deve ter **um leve cheiro de cloro**. <!-- picto: none -->
4. **Não cheira**: coloque outra dose igual e espere mais **15 minutos**. <!-- picto: time -->
5. Gosto forte demais de cloro: passe de um recipiente limpo para outro várias vezes <!-- picto: none -->
   e deixe destampada por algumas horas.

🧰 [Temporizador: 30 min](tool:temporizador?min=30&label=%C3%81gua%20sanit%C3%A1ria) <!-- picto: time -->

## 4. Desinfetar os recipientes antes de enchê-los

1. Lave o recipiente e a tampa com água e sabão, e enxágue. <!-- picto: wash -->
2. Coloque dentro **1 colher de chá (5 ml) de água sanitária em 1 L de água**, tampe e agite <!-- picto: none -->
   para molhar tudo por dentro.
3. Espere **30 segundos**, esvazie e deixe secar ao ar (ou enxágue com <!-- picto: none -->
   água já potável).

Para guardar a água tratada: [Armazenar água](almacenar-agua.md). <!-- picto: water -->

## 5. Se só tiver cloro granulado (hipoclorito de cálcio)

É **muito concentrado**: primeiro se faz uma **solução-mãe**. <!-- picto: none -->

1. Ao ar livre, de óculos: **1 colher de chá cheia (uns 7 g)** em
   **7,5 L de água**. Mexa até dissolver. <!-- picto: goggles -->
2. Para tornar potável: **1 parte de solução-mãe para 100 de água** <!-- picto: none -->
   (um copo de 250 ml para 25 L). Espere 30 minutos, como com a água sanitária.
3. Guarde a solução-mãe tampada, no escuro, etiquetada e longe de crianças. <!-- picto: none -->

## ⚠️ Não faça

- Não use água sanitária com **perfume, detergente** nem "multiuso", nem **pastilhas de <!-- picto: none -->
  piscina** (levam estabilizantes e outros produtos).
- Não jogue os grânulos **secos** direto na caixa d'água nem os misture com <!-- picto: none -->
  ácidos, amoníaco ou outros produtos: veja [Produtos químicos que não se misturam](../higiene/quimicos-que-no-se-mezclan.md).
- A água sanitária **não remove** gasolina, produtos químicos nem metais.
- Não coloque "um pouquinho a olho": pouca demais não desinfeta, e demais <!-- picto: none -->
  faz mal.
