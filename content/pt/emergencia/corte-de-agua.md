---
id: emergencia-corte-de-agua
category: emergencia
type: guide
priority: P0
read_time: 2
title: Falta de água
tags: [água, falta de água, sem água, reserva, aviso de ferver, seca]
review: cross-checked
sources:
  - CDC — Make Water Safe During an Emergency (2026)
  - CDC — How to Find Clean Water in an Emergency (2026)
  - "OMS — Hand Hygiene: Why, How & When (2009)"
  - "Cruz Vermelha Americana — Flood Safety: encher banheira e pias; essa água, só para o vaso sanitário e limpeza (consultado em 2026)"
  - "Governo de Alberta — Water shortages: balde de água não potável para o vaso sanitário (consultado em 2026)"
usb:
  - zim: appropedia_en_all_maxi
card:
  - "**Encha** garrafas, panelas e banheira assim que avisarem"
  - "Se a água da torneira **não for segura**: nem beber, cozinhar, dentes, gelo nem mamadeiras"
  - "Divida: **beber primeiro**, depois cozinhar, depois higiene"
  - "Água escondida: **boiler/aquecedor**, caixa da descarga (não o vaso), gelo, conservas"
  - "Na dúvida, **torne-a potável**"
  - "**Nunca**: radiadores, piscina ou água com combustível ou produtos químicos"
---

# 🚱 Falta de água

```decision
start: q1
nodes:
  q1: { ask: "A água já foi cortada?", yes: now, no: soon }
  now:  { result: "Siga os passos abaixo." }
  soon: { result: "Avisaram você de um corte: prepare-se antes.", guide: aviso-corte-de-agua }
```

## Agora

1. **Encha** garrafas, panelas e a banheira **assim que** avisarem do corte <!-- picto: water -->
   (a da banheira, só para limpeza e o vaso sanitário).
2. Se disserem que a água da torneira **não é segura**: não use para beber, <!-- picto: danger -->
   cozinhar, escovar os dentes, lavar louça, mãos, fazer gelo nem mamadeiras.
3. Divida: **beber primeiro**, depois cozinhar, depois higiene. <!-- picto: water -->
   Quanto é preciso: [quanta água guardar](../agua/cuanta-guardar.md).

## Água escondida em casa

| Serve | Condição |
|---|---|
| **Boiler / aquecedor** de água | Não o circuito de calefação |
| **Caixa da descarga** (não o vaso) | Limpa e sem pastilhas de limpeza |
| **Cubos de gelo** | Feitos com água segura |
| Líquido de **conservas** de frutas e verduras | — |

Se tiver dúvida, **torne-a potável**: [tornar a água potável](../agua/potabilizar.md).

## Economizar

- Lave as mãos com pouca água e sabão, ou álcool em gel se não estiverem
  visivelmente sujas.
- Vaso sanitário: dê a descarga com um balde de água já usada, não toda vez. <!-- picto: toilet -->

## ⚠️ Não faça

- Beber água de **radiadores ou caldeiras** de calefação.
- Beber água de **piscina ou spa** (serve só para limpeza).
- Usar água com **combustível ou produtos químicos**: nem ferver nem água sanitária
  resolvem.

➕ Mais informações nos Pacotes: *Appropedia*.
