---
id: comida-raciones
category: comida
type: calculator
priority: P1
read_time: 3
title: Rações
tags: [comida, rações, calorias, kcal, calculadora, reserva, racionar]
review: sourced
sources:
  - "Projeto Esfera — Manual Esfera, norma de segurança alimentar (2018): 2.100 kcal por pessoa e dia"
  - "Global Food Security Cluster — Handbook: Humanitarian and technical standards (consultado em 2026)"
  - FEMA / Cruz Vermelha Americana — Food and Water in an Emergency, FEMA 477 (2004)
  - "USDA — FoodData Central (kcal/100 g cru: arroz branco 365, macarrão seco 371, lentilhas 352)"
usb:
  - zim: appropedia_en_all_maxi
  - zim: usda-2015_en
---

# 🍲 Rações

## Regra rápida

**2.100 kcal por pessoa e dia.** É o número que as organizações <!-- picto: food -->
humanitárias (norma Esfera) usam para planejar em emergências. É uma **média**:
crianças pequenas precisam de menos; quem faz trabalho físico pesado ou passa frio, de mais.

## Calculadora: calorias

```calculator
id: comida-kcal
inputs:
  - key: personas
    label: Pessoas
    default: 1
    min: 1
  - key: dias
    label: Dias
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal por pessoa e dia
    default: 2100
    min: 1000
    step: 100
    hint: "2.100 = média em emergências (Esfera)."
formula: personas * dias * kcal_persona
output:
  key: kcal
  label: Calorias totais
  round: up
  unit: kcal
```

## Calculadora: comida seca

Equivalente em alimentos secos como arroz, macarrão ou leguminosas <!-- picto: food -->
(**≈ 350 kcal por 100 g**, sem cozinhar).

```calculator
id: comida-kg-seco
inputs:
  - key: personas
    label: Pessoas
    default: 1
    min: 1
  - key: dias
    label: Dias
    default: 3
    min: 1
  - key: kcal_persona
    label: kcal por pessoa e dia
    default: 2100
    min: 1000
    step: 100
constants:
  kcal_por_kg: 3500
formula: ceil(personas * dias * kcal_persona / kcal_por_kg * 10) / 10
output:
  key: kg
  label: Quilos de comida seca
  unit: kg
  decimals: 1
```

| Pessoas | Dias | kcal | Comida seca |
|---|---|---|---|
| 1 | 3 | 6.300 | **1,8 kg** |
| 2 | 3 | 12.600 | **3,6 kg** |
| 4 | 3 | 25.200 | **7,2 kg** |
| 4 | 14 | 117.600 | **33,6 kg** |

É só **energia**: combine cereais com leguminosas, latas de peixe ou carne, <!-- picto: none -->
óleo, castanhas e frutas para ter proteínas e vitaminas.

<!-- Verificado em 17 nov 2026 no USDA FoodData Central: arroz branco cru 365 (fdcId 169756), macarrão seco 371 (169736), lentilhas cruas 352 (172420) kcal/100 g. 350 é uma média prudente. -->

## Se a comida acabar

- Com **pouca atividade**, uma pessoa saudável aguenta bastante tempo com **a <!-- picto: food -->
  metade** do que come normalmente.
- A comida **pode ser racionada**; a **água, não**.
- **Não racionem** para **crianças nem grávidas**.
- Faça pelo menos **uma refeição completa** por dia.
- Com pouca água: **evite o salgado** e coma enlatados com muito líquido.

Despensa: veja [Despensa básica](despensa-basica.md). <!-- picto: none -->

## ⚠️ Não faça

- Não reduza a comida de quem faz trabalho físico (carregar, cavar, cuidar).
- Não coma comida duvidosa para não jogar fora: veja
  [Conservar sem geladeira](conservar-sin-nevera.md).

➕ Mais informações nos Pacotes: *Appropedia* e *USDA*.
