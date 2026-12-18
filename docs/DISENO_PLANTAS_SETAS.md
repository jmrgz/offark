# Biblioteca de plantas y setas con fotos (F68) — fuentes y licencias

Investigación del 18 dic 2026, hecha en la web. Requisito: que se pueda redistribuir, también en pendrives que se vendan.
Por eso valen dominio público, CC0, CC BY y CC BY-SA, y **no** valen NC ni ND.

No hay ningún ZIM hecho que sirva. En Kiwix solo está Wikispecies (en), que es sobre todo taxonomía. **Hay que montar el nuestro.**

| # | Fuente | Fotos | Idiomas | Licencia | Veredicto |
|---|---|---|---|---|---|
| 1 | Wikipedia: artículos elegidos (comestibles, medicinales, tóxicas, setas) | Sí, de Commons | es/en/fr/pt | Texto CC BY-SA 4.0 | ✅ Base principal |
| 2 | Wikimedia Commons | Sí | — | No admite NC ni ND ([Commons:Licensing](https://commons.wikimedia.org/wiki/Commons:Licensing)). Licencia por archivo | ✅ Guardar autor y licencia de cada foto. Descartar las que solo tengan GFDL |
| 3 | USDA NRCS PLANTS (Plant Guides) | En parte | en | Texto libre. Fotos de dominio público o con copyright | 🟡 Solo Norteamérica, y solo fotos de dominio público |
| 4 | Mushroom Observer | Sí | en | Cada usuario elige su CC. Por defecto CC BY-SA, pero hay NC y ND | 🟡 Filtrar: solo CC0, CC BY y CC BY-SA |
| 5 | iNaturalist Open Data | Sí | — | CC por foto. Por defecto CC BY-NC | 🟡 Filtrar. Sus condiciones **prohíben entrenar IA comercial** (afecta a F67) |
| 6 | Tela Botanica / eFlore | Sí | fr | Fotos CC BY-SA. Faltan las condiciones generales | 🟡 Confirmar |
| 7 | US Army FM 21-76 (1992), apéndices B y C | Dibujos | en | Obra federal de EE. UU.: dominio público | 🟡 Complemento. FM 3-05.70 tiene distribución restringida |
| 8 | EMA, monografías de plantas medicinales | No | en | Reproducción autorizada citando la fuente | 🟡 Solo texto, para la parte medicinal |
| 9 | FDA Bad Bug Book / Instituto Nacional de Toxicología | No | en/es | Sin frase expresa de reutilización | 🟡 Sin verificar del todo |
| 10 | Guías autonómicas de setas (p. ej. Madrid, Micetismos) | Sí | es | Fotos de terceros con autorización | ❌ Las fotos no |
| 11 | Flora iberica (RJB-CSIC) | Dibujos | es | CC BY-NC-SA | ❌ NC |
| 12 | PFAF | Sí | en | Texto con copyright, imágenes NC | ❌ |
| 13 | Anthos, Flora-On, Flora e Funga do Brasil, MushroomExpert | Sí | es/pt/en | Licencia de las fotos sin confirmar | ❌ Hasta confirmarla |

## Plan propuesto
1. **Lista de 300 a 500 especies.** Primero las setas mortales y sus confusiones (Amanita phalloides, A. verna, A. virosa, Lepiota, Cortinarius, Galerina, Gyromitra, Inocybe). Luego las plantas tóxicas de España y Europa (cicuta, Oenanthe, Digitalis, Atropa, Datura, adelfa, tejo, Aconitum, Veratrum frente a Gentiana). Después las comestibles y medicinales.
2. **Texto:** artículos de Wikipedia en es/en/fr/pt de esas especies (mwoffliner con lista de artículos, o nuestro `PcZimWriter`). El resultado queda en CC BY-SA 4.0.
3. **Fotos:** de Commons, y si faltan, de iNaturalist o Mushroom Observer. Solo se admiten CC0, PDM, CC BY y CC BY-SA. Al menos 2 o 3 fotos por especie, y la comestible junto a la tóxica que se le parece.
4. **Créditos:** autor, licencia y origen en el pie de cada foto, y una página general de créditos.
5. **Aviso en cada página:** «no consumir nada solo por esta guía». Nunca identificar setas solo con la guía.

Sin verificar: las condiciones actuales de USDA PLANTS (la web necesita JavaScript), la frase de distribución de FM 21-76 en una copia oficial, el Bad Bug Book, Tela Botanica, Anthos, Flora-On, Reflora y MushroomExpert.
