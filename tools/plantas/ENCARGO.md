# Encargo: fichas de la guía de plantas y setas peligrosas (F68)

Guía offline de la app OffArk para **no envenenarse**: las plantas y setas que más daño hacen y las comestibles con las que se
confunden. Sale como **beta, sin revisar por un experto**, así que la exactitud depende de este trabajo.

## Qué escribir

Un archivo `tools/plantas/lote-<letra>.yaml` con la clave `especies:` y una entrada por especie de tu lista, en el formato
exacto de `tools/plantas/especies.yaml` (léelo entero: es el modelo de tono, longitud y campos). Campos:

| Campo | Qué |
|---|---|
| `id` | el de tu lista, tal cual |
| `sci` | nombre científico aceptado hoy (el que usa iNaturalist) |
| `kind` | `fungus` o `plant` |
| `danger` | `deadly` (puede matar) · `severe` (muy tóxica, hospital) · `toxic` (daño serio pero raramente grave) · `contact` (daña la piel) · `edible` (solo como parecida de una peligrosa) |
| `regions` | las de tu lista: `eu` Europa · `na` Norteamérica (EE. UU. y Canadá) · `la` Latinoamérica · `oc` Australia y Nueva Zelanda |
| `names` | es/en/fr/pt; el primero es el nombre común principal en ese idioma, luego otros separados por comas. En `es` incluye nombres de España y, si los hay, de México |
| `recognise` | 3–4 frases: lo que se ve sin lupa y distingue de verdad (para setas: láminas, anillo, volva, pie, olor, dónde crece) |
| `effects` | solo en las peligrosas: qué parte es tóxica, qué hace, **cuánto tardan los síntomas**, y si cocinar no sirve |
| `where` | hábitat y época, en una o dos frases |
| `lookalikes` | en las peligrosas: con qué comestible (o qué otra) se confunde, con `diff` = cómo distinguirlas, en 4 idiomas. El enlace inverso (en la comestible) sale solo: **no** pongas `lookalikes` en las comestibles salvo que se confundan con otra peligrosa distinta |
| `fuentes` | lista de 2+ URLs que has consultado para esa especie (el programa no las enseña; son para la revisión) |

## Reglas

1. **Todas las cadenas entre comillas dobles**, también las de las listas (`- "Sombrero verde, liso."`). Sin comillas, YAML parte las frases por las comas.
2. **4 idiomas en todo** (es, en, fr, pt de Portugal). Frases cortas y claras, como el modelo. Sin tecnicismos sin explicar («volva: una bolsa en la base»).
3. **Comprueba cada peligrosa en al menos 2 fuentes independientes** (Wikipedia en inglés o en otro idioma + un centro toxicológico, universidad, organismo público, o una guía micológica seria). Lo que no puedas confirmar, no lo pongas. Si las fuentes discrepan, quédate con lo más prudente.
4. **Escribe con tus palabras**: no copies frases de las fuentes (los textos son CC BY-SA de OffArk).
5. **Nada anima a recolectar ni a comer**: sin recetas, sin «es un manjar». Las comestibles están para enseñar la diferencia.
6. Las `diff` deben ser rasgos que se ven en el campo, y si la confusión es traicionera, dilo («solo un experto las distingue: no comas ninguna»).
7. Usa en `lookalikes` solo ids de la lista general de abajo (pueden ser de otro lote).
8. No toques ningún otro archivo, no hagas commit, no ejecutes `build.py` sin `--check` (descargaría fotos).
9. Al acabar, valida: `python -I tools/plantas/build.py --check lote-<letra>.yaml` (desde la raíz del repo). Debe decir `ok`. Los avisos de «parecida desconocida» de ids de otros lotes son normales.

## Lista general de ids (para cruzar referencias)

Ya escritas (especies.yaml): amanita-phalloides, russula-virescens, agaricus-campestris, conium-maculatum, daucus-carota,
colchicum-autumnale, allium-ursinum.

**Lote A · setas de Europa** — peligrosas: amanita-virosa (eu), amanita-verna (eu), lepiota-brunneoincarnata (eu),
galerina-marginata (eu, na), cortinarius-orellanus (eu), cortinarius-rubellus (eu, na), gyromitra-esculenta (eu, na),
entoloma-sinuatum (eu, na), omphalotus-olearius (eu), clitocybe-rivulosa (eu, na), inocybe-erubescens (eu),
amanita-pantherina (eu, na), amanita-muscaria (eu, na), paxillus-involutus (eu, na), tricholoma-equestre (eu, na),
rubroboletus-satanas (eu), agaricus-xanthodermus (eu, na), coprinopsis-atramentaria (eu, na), hypholoma-fasciculare (eu, na),
scleroderma-citrinum (eu, na). Comestibles: macrolepiota-procera (eu, na), kuehneromyces-mutabilis (eu, na),
armillaria-mellea (eu, na), morchella-esculenta (eu, na), cantharellus-cibarius (eu), amanita-caesarea (eu),
amanita-rubescens (eu, na), calocybe-gambosa (eu), marasmius-oreades (eu, na), boletus-edulis (eu, na), coprinus-comatus (eu, na),
lycoperdon-perlatum (eu, na), hypholoma-capnoides (eu, na), clitopilus-prunulus (eu, na), lactarius-deliciosus (eu).

**Lote B · plantas de Europa** — peligrosas: cicuta-virosa (eu), oenanthe-crocata (eu), aconitum-napellus (eu),
digitalis-purpurea (eu, na), convallaria-majalis (eu, na), veratrum-album (eu), atropa-belladonna (eu),
mandragora-autumnalis (eu), datura-stramonium (eu, na, la, oc), hyoscyamus-niger (eu), bryonia-dioica (eu),
coriaria-myrtifolia (eu), sambucus-ebulus (eu), aesculus-hippocastanum (eu, na), nerium-oleander (eu, na, la, oc),
taxus-baccata (eu), ricinus-communis (eu, na, la, oc), arum-maculatum (eu), heracleum-mantegazzianum (eu, na),
ecballium-elaterium (eu), laburnum-anagyroides (eu), solanum-dulcamara (eu, na). Comestibles: apium-graveolens (eu),
foeniculum-vulgare (eu, na, la, oc), gentiana-lutea (eu; medicinal, no comestible: ponla como `edible` pero dilo en `recognise`),
vaccinium-myrtillus (eu), prunus-spinosa (eu), rubus-fruticosus (eu), sambucus-nigra (eu), castanea-sativa (eu),
borago-officinalis (eu), rumex-acetosa (eu, na), asparagus-acutifolius (eu).

**Lote C · setas de Norteamérica** — peligrosas: amanita-bisporigera (na), amanita-ocreata (na), pholiotina-rugosa (na, eu),
chlorophyllum-molybdites (na, la, oc), omphalotus-illudens (na), omphalotus-olivascens (na), amanita-smithiana (na),
russula-emetica (eu, na), hebeloma-crustuliniforme (eu, na), turbinellus-floccosus (na). Comestibles:
chlorophyllum-rhacodes (eu, na), cantharellus-formosus (na), cantharellus-lateritius (na), tricholoma-murrillianum (na;
matsutake del oeste), calvatia-gigantea (eu, na), laetiporus-sulphureus (eu, na), pleurotus-ostreatus (eu, na),
morchella-americana (na).

**Lote D · plantas de Norteamérica** — peligrosas: cicuta-maculata (na), toxicoscordion-venenosum (na), veratrum-viride (na),
phytolacca-americana (na, eu), toxicodendron-radicans (na), toxicodendron-diversilobum (na), toxicodendron-vernix (na),
menispermum-canadense (na), podophyllum-peltatum (na), ageratina-altissima (na), kalmia-latifolia (na),
actaea-pachypoda (na), arisaema-triphyllum (na), pastinaca-sativa (eu, na; `contact`: la savia quema con el sol).
Comestibles: allium-tricoccum (na), allium-canadense (na), camassia-quamash (na), vitis-riparia (na),
sambucus-canadensis (na), rhus-typhina (na).

**Lotes E, F, G (19 dic)** — E: setas de Latinoamérica (amanita-arocheae, amanita-toxica, amanita-jacksonii). F: plantas de
Latinoamérica y tropicales compartidas con Oceanía (brugmansia-suaveolens, cascabela-thevetia, abrus-precatorius, melia-azedarach,
lantana-camara, jatropha-curcas, hura-crepitans, hippomane-mancinella, manihot-esculenta, cestrum-parqui, dieffenbachia-seguine,
blighia-sapida, lithrea-caustica, metopium-toxiferum, nicotiana-glauca, karwinskia-humboldtiana, petroselinum-crispum,
psidium-guajava). G: Australia y Nueva Zelanda (omphalotus-nidiformis, chlorophyllum-brunneum, coriaria-arborea,
corynocarpus-laevigatus, urtica-ferox, dendrocnide-moroides, macrozamia-communis, solanum-nigrum, zantedeschia-aethiopica,
phytolacca-octandra, toxicodendron-succedaneum, gloriosa-superba, euphorbia-peplus). Las regiones de especies ya escritas se
amplían con `python -I tools/plantas/extend.py id:la,oc …`.
