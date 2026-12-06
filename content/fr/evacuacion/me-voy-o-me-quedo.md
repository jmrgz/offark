---
id: evacuacion-me-voy-o-me-quedo
category: evacuacion
type: decision
priority: P0
read_time: 1
title: Je pars ou je reste ?
tags: [évacuer, confinement, rester, décider, abri]
review: sourced
sources:
  - Ready.gov (FEMA) — Evacuation (2026)
  - Ready.gov (FEMA) — Shelter (2026)
  - Ready.gov (FEMA) — Radiation Emergencies (2026)
card:
  - "**Les ordres officiels priment** : évacuer ou se confiner"
  - "Feu, eau qui monte ou dégâts et vous pouvez sortir en sécurité → **partez tout de suite**"
  - "Si sortir oblige à traverser feu, fumée ou eau → **restez**, montez et faites des signaux"
  - "Eau, nourriture, lumière et médicaments pour 3 jours → **restez** informé"
  - "Nuage chimique ou radioactif : en général, **restez à l'intérieur**"
  - "Si vous partez, **partez tôt** et laissez un mot"
---

# 🤔 Je pars ou je reste ?

**Les ordres officiels priment.** S'il n'y en a aucun, répondez :

```decision
start: q1
nodes:
  q1: { ask: "Les autorités ont-elles ordonné d'évacuer ?", yes: go, no: q2 }
  q2: { ask: "Ont-elles demandé de se confiner (rester à l'intérieur) ?", yes: shelter, no: q3 }
  q3: { ask: "Y a-t-il du feu, de l'eau qui monte ou des dégâts chez vous ?", yes: q4, no: q5 }
  q4: { ask: "Pouvez-vous sortir sans traverser feu, fumée ni eau qui court ?", yes: go, no: trapped }
  q5: { ask: "Avez-vous eau, nourriture, lumière et médicaments pour 3 jours ?", yes: stay, no: q6 }
  q6: { ask: "Pouvez-vous aller en sécurité chez quelqu'un ou dans un abri ?", yes: refuge, no: stay }
  go:      { result: "Partez tout de suite. Prenez le sac et prévenez votre contact.", guide: evacuar-en-coche }
  shelter: { result: "Entrez, fermez et calfeutrez. Écoutez la radio.", guide: nube-toxica }
  trapped: { result: "Ne sortez pas. Montez le plus haut possible et faites des signaux pour demander de l'aide.", guide: sos-y-senales }
  stay:    { result: "Restez chez vous et restez informé.", guide: kit-72h-casa }
  refuge:  { result: "Allez dans un abri officiel ou chez quelqu'un de confiance.", guide: refugios-oficiales }
```

## À retenir

- **Partez tôt** : avant que la météo ou la circulation vous bloquent.
- Si vous partez : [en voiture](evacuar-en-coche.md) ou [à pied](evacuar-a-pie.md). <!-- picto: none -->
  Laissez un mot indiquant **quand** vous êtes parti et **où**.
- Nuage chimique ou radioactif : en général, **restez à l'intérieur** →
  [nuage toxique](../emergencia/nube-toxica.md),
  [accident nucléaire](../emergencia/accidente-nuclear.md).
