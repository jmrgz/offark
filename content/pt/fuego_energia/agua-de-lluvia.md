---
id: fuego_energia-agua-de-lluvia
category: fuego_energia
type: guide
priority: P2
read_time: 3
title: Coletar água da chuva
tags: [chuva, água, telhado, calha, cisterna, primeira lavagem, desviador, cloro]
review: cross-checked
sources:
  - "CDC — Collecting Rainwater and Your Health: An Overview (acessado em 2026)"
  - Department of Health, Western Australia — Water tanks on your property (acessado em 2026)
  - Texas Water Development Board — The Texas Manual on Rainwater Harvesting, 3.ª ed. (2005)
  - Texas Water Development Board — Rainwater Volumes from Roof Runoff (acessado em 2026)
  - NSW Health (Austrália) — Rainwater and bushfires (acessado em 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# 🌧️ Coletar água da chuva

Um telhado coleta **muita** água: **1 mm de chuva sobre 1 m² = 1 litro**. <!-- picto: none -->
Mas a água da chuva **não é potável** ao ser coletada: leva poeira,
fezes de pássaros e resíduos do telhado. **Desinfete-a sempre** antes de
beber ou cozinhar com ela.

![Esquema: calha, primeira lavagem e cisterna](../../_assets/fuego_energia/agua-lluvia-primer-lavado.svg)

## 1. Qual telhado serve

| ✅ Serve | ❌ Não colete de |
|---|---|
| Telha, cimento, chapa galvanizada ou pintada, policarbonato, ardósia | Madeira **tratada** (creosoto, sais de cobre), manta asfáltica ou **tintas com chumbo** |
| | Áreas sob uma **chaminé** de lenha ou saídas de ar-condicionado ou aquecedor |
| | Telhados ou calhas com **chumbo** (arremates, soldas) |

Corte os galhos que pendem sobre o telhado e retire os poleiros de pássaros
(fios, antenas) se puder.

## 2. Montar o sistema

1. **Limpe calhas** e tubos de descida de folhas antes da temporada de chuvas.
2. Ponha uma **grade** ou tela na entrada do tubo de descida (retém folhas).
3. Instale um **desviador de primeira lavagem** (veja o esquema): um tubo vertical <!-- picto: none -->
   fechado embaixo que se enche com a primeira água, a mais suja. Quando está
   cheio, o resto passa para a cisterna. **Esvazie-o** depois de cada chuva.
4. Cisterna **opaca e tampada** (a luz cria algas), com **tela fina** contra
   mosquitos na entrada e no ladrão.
5. Torneira de saída **alguns centímetros acima do fundo**: o lodo fica <!-- picto: none -->
   embaixo.

Se você não tem desviador: **deixe escorrer os primeiros minutos** de cada chuva <!-- picto: none -->
para fora da cisterna. Depois de vários dias secos, deixe escorrer mais.

## 3. Quanta água você pode coletar

```calculator
id: lluvia-litros
inputs:
  - key: m2
    label: Área do telhado (m², em planta)
    default: 20
    min: 1
    hint: "Meça o chão que ele cobre, não a inclinação."
  - key: mm
    label: Chuva (mm)
    default: 10
    min: 1
    hint: "Chuva moderada de um dia ≈ 5–20 mm."
constants:
  rendimiento: 0.8
formula: m2 * mm * rendimiento
output:
  key: litros
  label: Litros aproveitáveis
  round: down
  unit: L
```

Perde-se um pouco (~20 %) com respingos, evaporação e primeira lavagem: é o <!-- picto: none -->
rendimento de 80 % que a agência de águas do Texas usa.

```calculator
id: lluvia-primer-lavado
inputs:
  - key: m2
    label: Área do telhado (m²)
    default: 20
    min: 1
  - key: l_m2
    label: Litros a desviar por m²
    default: 0.5
    min: 0.4
    step: 0.1
    hint: "0,4–0,8 L/m². Use o valor alto se o telhado estiver sujo."
formula: m2 * l_m2
output:
  key: litros
  label: Primeira lavagem a desviar
  round: up
  unit: L
```

## 4. Antes de beber

1. Se estiver turva, deixe-a **descansar** e filtre-a com um pano.
2. **Ferva** 1 minuto ou use **água sanitária apropriada** para água de beber: veja
   [Tornar a água potável](../agua/potabilizar.md).
3. Para toda a cisterna, com água sanitária a **12,5 %** (cloro líquido de piscina,
   sem estabilizante): **40 ml para cada 1.000 L** de água que houver dentro.
   Misture e espere **pelo menos 2 horas**.
4. Sem desinfetar, use-a só para **lavar, descarga do vaso ou regar** <!-- picto: none -->
   plantas que não se comem cruas.

## 5. Manutenção

| A cada… | Faça |
|---|---|
| Chuva | Esvaziar o desviador de primeira lavagem |
| Mês | Revisar telas e tampa; nada de larvas de mosquito |
| Temporada | Limpar calhas e grades |
| 2–3 anos | Tirar o lodo do fundo |

## ⚠️ Não faça

- Beber água da chuva **sem ferver ou desinfetar**.
- Coletar depois de um **incêndio** próximo com cinzas no telhado:
  desconecte o tubo de descida e deixe a **primeira chuva** (ou uma lavagem do
  telhado) ir para o chão. Se já entrou cinza, esvazie e limpe a cisterna.
- Coletar de telhados com amianto **quebrado ou lixado**.
- Usar cloro de piscina **estabilizado** (com ácido cianúrico) nem pastilhas de
  piscina.
- **Entrar** na cisterna para limpá-la: falta ar.
- Ligar a cisterna às tubulações de água da rede.

Mais: [Armazenar água](../agua/almacenar-agua.md) ·
[Quanta água guardar](../agua/cuanta-guardar.md) ·
[Filtro caseiro](../agua/filtro-casero.md).

➕ Mais informações nos Pacotes: *Appropedia*.
