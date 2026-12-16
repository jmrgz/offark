---
id: huerto_animales-cultivos-caloricos
category: huerto_animales
type: calculator
priority: P2
read_time: 3
title: Cultivos que dão calorias
tags: [horta, calorias, kcal, batata, batata-doce, feijão, milho, abóbora, área, calculadora]
review: sourced
sources:
  - "FAO — FAOSTAT, produtividades médias mundiais 2024 (via Our World in Data): batata 22,9 t/ha, milho 5,8 t/ha, feijão seco 0,9 t/ha"
  - Mississippi State University Extension — Vegetable Gardens, Planting Guide (colheita média por 30 m de fileira e dias até a colheita) (consultado em 2026)
  - "Iowa State University Extension — All About Beans (feijão seco: 70–110 dias) (consultado em 2026)"
  - Mississippi State University Extension — Sweet potatoes (fileiras a 90–120 cm) e P2905 Growing pumpkins (fileiras a 1,2–2,4 m) (consultado em 2026)
  - Michigan State University Extension — Are we interpreting corn hybrid maturity ratings correctly? (dias reais até a maturidade do grão) (consultado em 2026)
  - USDA — FoodData Central (kcal por 100 g, cru)
  - "Projeto Esfera — Manual Esfera (2018): 2.100 kcal por pessoa e dia"
usb:
  - zim: appropedia_en_all_maxi
---

# 🥔 Cultivos que dão calorias

Alfaces e tomates dão vitaminas, mas **não alimentam**. Se a horta tiver que <!-- picto: food -->
dar de comer, plante principalmente **batata, batata-doce, milho, feijão seco e abóbora**.

## 1. Comparativo

| Cultivo | kg por m² (média) | kcal por 100 g | **kcal por m²** | Dias até a colheita |
|---|---|---|---|---|
| **Batata** | ~2,3 | 77 | **~1.750** | ~100 (precoces 70–90) |
| **Milho** (grão seco) | ~0,6 | 365 | **~2.100** | ~120–145 |
| **Batata-doce** | ~1,5 | 86 | **~1.300** | ~120 |
| **Abóbora** de inverno | ~0,8 | ~45 | **~350** | ~90 |
| **Feijão seco** | ~0,1 | 347 | **~300** | 70–110 |

Batata-doce e abóbora: colheita por fileira da Mississippi State, com fileiras a ~1 m <!-- picto: none -->
(batata-doce) e ~1,8 m (abóbora). O milho para grão demora mais que o doce: até
o grão amadurecer na planta.

- São **médias mundiais**, com adubo e irrigação. Em uma horta sem adubos, com <!-- picto: none -->
  pragas ou pouca água, conte com **a metade ou menos**.
- A **batata** dá muita energia **em pouco tempo**: é a aposta mais segura.
- O **feijão** dá poucas calorias por m², mas fornece **proteína** e melhora a
  terra. Combine-o com milho ou batata.
- A abóbora e a batata-doce **se guardam por meses** sem geladeira
  ([Conservar a colheita](conservar-cosecha.md)).

## 2. Calculadora: área necessária

```calculator
id: huerto-m2-calorias
inputs:
  - key: personas
    label: Pessoas
    default: 1
    min: 1
  - key: parte
    label: "% das calorias que a horta fornecerá"
    default: 50
    min: 5
    max: 100
    step: 5
    hint: "O resto, da despensa, de animais etc."
  - key: kcal_m2
    label: kcal por m² e por ano
    default: 1000
    min: 200
    step: 100
    hint: "1.000 = prudente para horta caseira com batata e milho. Veja a tabela."
constants:
  kcal_persona_ano: 766500
formula: ceil(personas * kcal_persona_ano * parte / 100 / kcal_m2)
output:
  key: m2
  label: Área cultivada
  unit: m²
```

A conta: **2.100 kcal × 365 dias** por pessoa (norma Esfera), uma colheita por ano.

| Pessoas | 50 % das calorias | 100 % das calorias |
|---|---|---|
| 1 | **~380 m²** | ~770 m² |
| 2 | ~770 m² | ~1.530 m² |
| 4 | ~1.530 m² | ~3.070 m² |

É **muito terreno** e muito trabalho. Comece pequeno e vá ampliando.

## 3. Dicas

1. Plante na época certa ([Calendário de plantio](calendario-siembra.md)). <!-- picto: plant -->
2. Adube com **composto** ([Composto](compost.md)): dobra facilmente a colheita.
3. Guarde **sementes** das melhores plantas ([Guardar sementes](guardar-semillas.md)).
4. Se o milho for sua base, coma-o com **feijão** e outros alimentos: o milho sozinho
   causa carências (pelagra).

## ⚠️ Não faça

- Comer partes **verdes** da batata, nem suas folhas ou frutos.
- Contar com a colheita **antes de tê-la**: granizo, pragas ou seca podem
  arruiná-la. Mantenha a despensa.
- Comer feijão seco **cru ou mal cozido**: ferva-o bem.

Mais: [Cultivar batatas](patatas.md) · [Trigo e outros cereais](trigo-y-cereales.md) · [Começar uma horta](empezar-huerto.md) · [Rações](../comida/raciones.md).

➕ Mais informações nos Pacotes: *Appropedia*.
