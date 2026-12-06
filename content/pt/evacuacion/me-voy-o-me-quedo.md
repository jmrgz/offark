---
id: evacuacion-me-voy-o-me-quedo
category: evacuacion
type: decision
priority: P0
read_time: 1
title: Eu vou ou fico?
tags: [evacuar, confinar, ficar, decidir, abrigo]
review: sourced
sources:
  - Ready.gov (FEMA) — Evacuation (2026)
  - Ready.gov (FEMA) — Shelter (2026)
  - Ready.gov (FEMA) — Radiation Emergencies (2026)
card:
  - "**As ordens oficiais valem mais**: evacuar ou se confinar"
  - "Fogo, água subindo ou danos e você pode sair com segurança → **vá já**"
  - "Se sair obriga a cruzar fogo, fumaça ou água → **fique**, suba e faça sinais"
  - "Água, comida, luz e remédios para 3 dias → **fique** informado"
  - "Nuvem química ou radioativa: o normal é **ficar dentro**"
  - "Se for embora, **vá cedo** e deixe um bilhete"
---

# 🤔 Eu vou ou fico?

**As ordens oficiais valem mais.** Se não houver nenhuma, responda:

```decision
start: q1
nodes:
  q1: { ask: "As autoridades ordenaram evacuar?", yes: go, no: q2 }
  q2: { ask: "Pediram para se confinar (ficar dentro)?", yes: shelter, no: q3 }
  q3: { ask: "Há fogo, água subindo ou danos na sua casa?", yes: q4, no: q5 }
  q4: { ask: "Você consegue sair sem cruzar fogo, fumaça nem água corrente?", yes: go, no: trapped }
  q5: { ask: "Você tem água, comida, luz e remédios para 3 dias?", yes: stay, no: q6 }
  q6: { ask: "Você consegue ir com segurança à casa de alguém ou a um abrigo?", yes: refuge, no: stay }
  go:      { result: "Vá já. Pegue a mochila e avise seu contato.", guide: evacuar-en-coche }
  shelter: { result: "Entre, feche e vede. Escute o rádio.", guide: nube-toxica }
  trapped: { result: "Não saia. Suba para o ponto mais alto e faça sinais para pedir ajuda.", guide: sos-y-senales }
  stay:    { result: "Fique em casa e continue informado.", guide: kit-72h-casa }
  refuge:  { result: "Vá a um abrigo oficial ou à casa de alguém de confiança.", guide: refugios-oficiales }
```

## Lembre-se

- **Vá cedo**: antes que o tempo ou o trânsito prendam você.
- Se for embora: [de carro](evacuar-en-coche.md) ou [a pé](evacuar-a-pie.md). <!-- picto: none -->
  Deixe um bilhete dizendo **quando** você saiu e **para onde**.
- Nuvem química ou radioativa: o normal é **ficar dentro** →
  [nuvem tóxica](../emergencia/nube-toxica.md),
  [acidente nuclear](../emergencia/accidente-nuclear.md).
