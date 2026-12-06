---
id: orientacion-coordenadas
category: orientacion
type: guide
priority: P1
read_time: 3
title: Coordonnées
tags: [coordonnées, GPS, latitude, longitude, UTM, position, sans données, téléphone]
review: sourced
sources:
  - Armée américaine — FM 3-25.26 Map Reading and Land Navigation, chap. 4 "Grids" (2001)
  - Université du Nouveau-Brunswick (Géodésie) — How does GPS work? (consulté en 2026)
  - "Instituto Geográfico Nacional — Fiche du point géodésique 55933 (coordonnées UTM en ED50 et ETRS89), consulté en 2026"
---

# 📍 Coordonnées

Des coordonnées disent **où vous êtes** à quelques mètres près. Elles servent à
retourner à un endroit, à guider quelqu'un ou à le noter sur la carte papier.

## 1. Les obtenir sur le téléphone sans données

Le **GPS fonctionne sans couverture ni données** : il écoute seulement les satellites.

1. Activez la **localisation**. Sortez à ciel ouvert (loin des grands immeubles).
2. Ouvrez le **GPS d'OffArk** (Outils → GPS), la [carte](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
   (appui long sur votre position) ou une autre appli de cartes hors ligne de Packs.
3. Patientez : sans données, la **première position** peut prendre plusieurs minutes. <!-- picto: wait -->
4. Regardez la **marge d'erreur** (± m). Attendez qu'elle baisse.
5. **Notez-les sur papier** avec l'heure. Éteignez ensuite la localisation pour économiser
   la batterie ([Économiser la batterie du téléphone](../fuego_energia/ahorrar-bateria.md)).

En mode avion, sur beaucoup de téléphones le GPS continue de fonctionner si vous
réactivez la localisation. Testez-le **avant** avec le vôtre.

🧰 [Voir mes coordonnées (GPS)](tool:gps) · [Enregistrer ce lieu dans mes points](tool:mapa?v=punto&gps=1)

## 2. Latitude et longitude

| | Ce qu'elle mesure | Plage |
|---|---|---|
| **Latitude** | Nord ou sud de l'équateur | 0–90° N / S |
| **Longitude** | Est ou ouest de Greenwich | 0–180° E / O |

On écrit **d'abord la latitude**. Un nombre **négatif** veut dire **sud** ou **ouest**.

| Format | Exemple (Puerta del Sol, Madrid) |
|---|---|
| Degrés décimaux | 40,4168, −3,7038 |
| Degrés, minutes, secondes | 40° 25′ 00″ N, 3° 42′ 14″ O |

| Un changement de… | Correspond à environ… |
|---|---|
| 1° de latitude | 111 km |
| 0,01° | 1,1 km |
| 0,0001° | 11 m |
| 1′ (minute) | 1,85 km |
| 1″ (seconde) | 31 m |

En longitude, les distances raccourcissent quand on s'éloigne de l'équateur.

## 3. UTM : coordonnées en mètres

C'est le quadrillage des cartes topographiques. Exemple : **30T 440300 4474250**

| Partie | Signification |
|---|---|
| **30T** | Zone (bandes de 6°) et bande de latitude |
| **440300** | X : mètres vers l'**est** |
| **4474250** | Y : mètres vers le **nord** (depuis l'équateur) |

- 100 en X ou en Y = **100 m**. Facile à mesurer sur la carte. <!-- picto: map -->
- L'Espagne péninsulaire utilise les zones **29, 30 et 31** ; les Canaries, **27–28**.
- Réglez l'appli sur le **même format** que votre carte (Réglages → format des <!-- picto: map -->
  coordonnées).

## ⚠️ À ne pas faire

- Mélanger les formats en lisant ou en dictant : dites toujours lequel vous utilisez.
- Utiliser les coordonnées d'une ancienne carte sans regarder son **datum** (dans la
  marge) : les anciennes cartes espagnoles en **ED50** sont décalées d'environ **200 m**
  par rapport au GPS (WGS84/ETRS89) ; à Madrid, environ 110 m en X et 210 m en Y.
- Laisser le GPS allumé toute la journée s'il n'y a aucun moyen de recharger le téléphone.

➕ Plus d'infos dans Packs : les cartes de votre zone, qui s'ouvrent dans la [Carte](tool:mapa) d'OffArk.
