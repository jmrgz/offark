---
id: agua-cuanta-guardar
category: agua
type: calculator
priority: P0
read_time: 2
title: Quanta água guardar
tags: [água, reserva, armazenar, calculadora, 72 horas]
review: sourced
sources:
  - FEMA / Ready.gov — Water
  - FEMA / Ready.gov — Build a Kit
  - Comissão Europeia — Estratégia da União de Preparação, JOIN(2025) 130 (autossuficiência mínima de 72 h)
  - "Projeto Esfera — Manual Esfera (2018), norma de abastecimento de água: sobrevivência 2,5–3 L/dia; mínimo 15 L/dia com higiene e cozinha"
  - "OMS/WEDC — Nota técnica n.º 9 para emergências (2013): quanta água é necessária"
  - "Suíça, Escritório Federal de Abastecimento Econômico do País (BWL) — Notvorrat: 9 L por pessoa (3 L/dia para beber e cozinhar)"
  - AAHA — Fluid Therapy Guidelines for Dogs and Cats (2024) e Merck Veterinary Manual — Maintenance Fluid Plan (água de animais de estimação)
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**4 litros por pessoa por dia** (beber e um pouco de higiene)"
  - "**Mínimo 3 dias**; se tiver espaço, mais"
  - "Exemplo: 4 pessoas × 3 dias = **48 L**"
  - "Mais se fizer calor (**pode dobrar**), crianças, amamentação ou doentes"
  - "Some água para os animais de estimação"
  - "**Não racione** a água de beber: beba o que precisar e procure mais"
---

# 💧 Quanta água guardar

## Regra rápida

**4 litros por pessoa por dia**, para beber e um mínimo de higiene
(1 galão ≈ 3,8 L, número do Ready.gov, arredondado).

**Mínimo 3 dias (72 horas)**, como recomenda a UE. Se tiver espaço, mais. <!-- picto: none -->

### Por que 4 litros e não menos?

| Número | De quem | O que cobre |
|---|---|---|
| **2,5–3 L** | OMS e Manual Esfera | Só beber e comer, para **sobreviver** (clima temperado, em repouso) |
| 2–3 L | Alguns países europeus (p. ex. Suíça: 3 L) | Beber e cozinhar, **sem** higiene |
| **~4 L** | Ready.gov (FEMA, EUA) | Beber + **higiene básica** |
| 15 L | Manual Esfera | Mínimo humanitário com higiene e cozinha, se chegar abastecimento |

Usamos **4 L**: dá margem para calor, esforço e lavar as mãos. <!-- picto: water -->
Se você não tem espaço para tanto, guarde **pelo menos 3 L por pessoa por dia só para beber**
e veja como [tornar potável](potabilizar.md) mais água.

## Calculadora

```calculator
id: agua-litros
inputs:
  - key: personas
    label: Pessoas
    default: 1
    min: 1
  - key: mascotas
    label: Animais de estimação
    default: 0
    min: 0
  - key: litros_mascota
    label: Litros por animal por dia
    default: 1
    min: 0
    step: 0.5
    hint: "Cachorro de 20 kg ≈ 1 L. Pergunte ao seu veterinário."
  - key: dias
    label: Dias
    default: 3
    min: 1
constants:
  litros_persona: 4
formula: (personas * litros_persona + mascotas * litros_mascota) * dias
output:
  key: litros
  label: Litros a guardar
  round: up
  unit: L
```

| Pessoas | Dias | Litros |
|---|---|---|
| 1 | 3 | **12 L** |
| 2 | 3 | **24 L** |
| 4 | 3 | **48 L** |
| 4 | 7 | **112 L** |
| 4 + cachorro médio | 3 | **51 L** |

## Guarde mais se…

- Fizer muito calor: **a necessidade pode dobrar**. <!-- picto: hot -->
- Houver crianças, mães que amamentam ou pessoas doentes.

## Como guardar

1. O melhor é **água engarrafada** comercial, lacrada.
2. Se você mesmo encher os recipientes: próprios para alimentos, limpos, bem fechados. <!-- picto: none -->
3. Lugar **fresco, escuro**, longe de combustíveis e produtos químicos.
4. Água envasada por você: **troque a cada 6 meses**. A comercial, conforme a validade.
5. Anote a data em cada recipiente.

<!-- Verificado em 17 nov 2026: Ready.gov (Water) diz "Never ration drinking water unless ordered to do so by authorities". Animais de estimação: AAHA 2024 (manutenção 60 ml/kg/dia cão, 40 gato) e Merck Veterinary Manual (30 × kg + 70 ml/dia): cão de 20 kg ≈ 0,7–1,2 L. -->

## ⚠️ Não faça

- Não use recipientes que tiveram água sanitária, produtos químicos ou combustível.
- Não conte com a torneira: numa interrupção, a água pode vir contaminada ou não vir.
- Não racione a água de beber (a menos que as autoridades indiquem): beba
  o que precisar hoje e procure mais para amanhã.

➕ Mais informações nos Pacotes: *Appropedia*.
