---
id: fuego_energia-cables-y-fusibles-12v
category: fuego_energia
type: guide
priority: P2
read_time: 4
title: "Eletricidade de 12 V: cabos, fusíveis e conexões"
tags: [12 V, cabo, bitola, fusível, bateria, inversor, conexões, tensão, multímetro, calculadora]
review: cross-checked
sources:
  - Victron Energy — Wiring Unlimited (consultado em 2026)
  - "Blue Sea Systems — Circuit protection: fusível a menos de 18 cm da bateria, segundo ABYC E-11 (consultado em 2026)"
  - "Battery University — BU-903: How to Measure State-of-charge (consultado em 2026)"
  - Renogy — Connecting the battery before solar panels (consultado em 2026)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "Ampères = **watts ÷ 12**"
  - "A 12 V o cabo fino **esquenta e perde**: curtos e grossos"
  - "**Fusível** no positivo, a **menos de 20 cm** da bateria"
  - "Vermelho **+**, preto **−**; terminais crimpados, não fita"
  - "Conecte o **+ primeiro**, o − por último; desconecte ao contrário"
  - "Inversor de 230 V: **mata igual a uma tomada**"
---

# 🔋 Eletricidade de 12 V: cabos, fusíveis e conexões

Com uma bateria de 12 V (de carro, de moto ou solar) você pode ter luz, rádio e <!-- picto: battery -->
carga de celulares por meses. 12 V não dá choque perigoso, mas um
**curto-circuito** derrete metal e **causa incêndios**. Montagem solar:
[Instalação solar pequena](solar-basico.md).

## 1. Quanta corrente

**Ampères = watts ÷ 12.** <!-- picto: none -->

| Aparelho | Watts | Ampères a 12 V |
|---|---|---|
| Luz LED | 5 | ~0,4 |
| Rádio | 10 | ~0,8 |
| Carregador USB duplo | 25 | ~2 |
| Geladeira de 12 V | 50 | ~4 |
| Inversor com notebook | 100 | ~9 |

## 2. Qual cabo

```calculator
id: cable-12v-mm2
inputs:
  - key: metros
    label: Distância da bateria ao aparelho (m, só ida)
    default: 3
    min: 0.1
    step: 0.5
  - key: amperios
    label: Corrente (A)
    default: 5
    min: 0.1
    step: 0.5
    hint: "Watts ÷ 12."
formula: metros * amperios / 10
output:
  key: mm2
  label: Bitola mínima do cabo (para perder ≤ 3 %)
  unit: mm²
  decimals: 1
```

Escolha a bitola comercial **igual ou maior** que o resultado e que aguente a corrente: <!-- picto: none -->

| Bitola | Corrente máxima (prudente) | Fusível típico |
|---|---|---|
| 1,5 mm² | 10 A | 7,5–10 A |
| 2,5 mm² | 16 A | 15 A |
| 4 mm² | 20 A | 20 A |
| 6 mm² | 30 A | 25–30 A |
| 10 mm² | 40 A | 40 A |
| 16 mm² | 60 A | 60 A |
| 25 mm² | 80 A | 80 A |
| 35 mm² | 100 A | 100 A |

## 3. Fusíveis

1. Um **fusível no cabo positivo**, a **menos de 20 cm** da bateria. <!-- picto: battery -->
2. Escolha um **um pouco maior** que a corrente normal (×1,25) e **menor** que o
   que o cabo aguenta (tabela acima). <!-- picto: none -->
3. Cada derivação com cabo mais fino leva **seu próprio fusível** menor. <!-- picto: none -->
4. Se um fusível queimar, **procure a causa** antes de trocá-lo, e coloque um da
   **mesma amperagem**. <!-- picto: none -->

## 4. Conexões

1. **Vermelho = positivo (+), preto = negativo (−).** Marque os cabos se não tiverem cor. <!-- picto: none -->
2. Emendas com **terminais crimpados** ou conector de barra (borne), e tubo termorretrátil ou fita
   isolante por cima. <!-- picto: tools -->
3. Na bateria, **terminais de olhal** bem apertados. Um borne frouxo <!-- picto: battery -->
   esquenta.
4. Conecte o **positivo primeiro** e o **negativo por último**. Para desconectar, <!-- picto: none -->
   **o negativo primeiro**.
5. Coloque uma **chave geral** ou chave seccionadora perto da bateria se puder. <!-- picto: battery -->
6. Prenda os cabos para que não rocem em bordas metálicas. <!-- picto: none -->

## 5. Quanta carga resta? (bateria de chumbo)

Meça com um multímetro **em repouso** (2–3 horas sem carregar nem gastar): <!-- picto: battery -->

| Volts | Carga aproximada |
|---|---|
| 12,7 | 100 % |
| 12,4 | 75 % |
| 12,2 | 50 % — **recarregue já** |
| 12,0 | 25 % |
| 11,9 ou menos | Vazia: está se estragando |

## 6. Bateria do carro e inversores

- Com o carro: use a tomada do acendedor (costuma aguentar **10–15 A**, uns <!-- picto: car -->
  120–180 W) ou ligue o motor por um tempo ao ar livre. Não deixe a bateria tão
  baixa que o carro não pegue.
- **Inversor** (12 V → 230 V): o que sai dele **mata igual a uma tomada de casa**. <!-- picto: danger -->
  Coloque-o **perto da bateria** com cabo grosso e fusível: um inversor de
  1.000 W puxa **uns 90 A**.
- Para carregar celulares e luzes, melhor **aparelhos de 12 V ou USB** diretos: se <!-- picto: phone -->
  perde menos que com um inversor.

## ⚠️ Não faça

- Não faça **ponte entre os bornes** com ferramentas, anéis ou relógios: <!-- picto: none -->
  tire os metais antes de trabalhar.
- Não coloque um fusível **maior** nem um prego ou papel-alumínio no lugar dele. <!-- picto: none -->
- Não emende cabos torcendo e passando fita para correntes altas. <!-- picto: none -->
- Não use fio fino de luminária para a bateria nem para o inversor. <!-- picto: none -->
- Não carregue baterias de chumbo em cômodos fechados nem perto de chamas ou faíscas. <!-- picto: none -->

Mais: [Baterias e solar](baterias-y-solar.md) · [Carregar o celular sem rede](cargar-movil-sin-red.md).

➕ Mais informações nos Pacotes: *Appropedia*.
