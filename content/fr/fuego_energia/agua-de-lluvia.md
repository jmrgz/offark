---
id: fuego_energia-agua-de-lluvia
category: fuego_energia
type: guide
priority: P2
read_time: 3
title: Récupérer l'eau de pluie
tags: [pluie, eau, toit, gouttière, citerne, premier lavage, dévier, chlore]
review: cross-checked
sources:
  - "CDC — Collecting Rainwater and Your Health: An Overview (consulté en 2026)"
  - Department of Health, Western Australia — Water tanks on your property (consulté en 2026)
  - Texas Water Development Board — The Texas Manual on Rainwater Harvesting, 3e éd. (2005)
  - Texas Water Development Board — Rainwater Volumes from Roof Runoff (consulté en 2026)
  - NSW Health (Australie) — Rainwater and bushfires (consulté en 2026)
usb:
  - zim: appropedia_en_all_maxi
---

# 🌧️ Récupérer l'eau de pluie

Un toit récupère **beaucoup** d'eau : **1 mm de pluie sur 1 m² = 1 litre**. <!-- picto: none -->
Mais l'eau de pluie n'est **pas potable** quand on la recueille : elle entraîne de la poussière,
des fientes d'oiseaux et des débris du toit. **Désinfectez-la toujours** avant de
la boire ou de cuisiner avec.

![Schéma : gouttière, premier lavage et citerne](../../_assets/fuego_energia/agua-lluvia-primer-lavado.svg)

## 1. Quel toit convient

| ✅ Convient | ❌ Ne récupérez pas sur |
|---|---|
| Tuile, ciment, tôle galvanisée ou laquée, polycarbonate, ardoise | Bois **traité** (créosote, sels de cuivre), carton bitumé ou **peintures au plomb** |
| | Zones sous une **cheminée** à bois ou des sorties de climatisation ou de chauffe-eau |
| | Toits ou gouttières avec du **plomb** (raccords, soudures) |

Coupez les branches qui dépassent au-dessus du toit et retirez les perchoirs
d'oiseaux (câbles, antennes) si vous le pouvez.

## 2. Monter le système

1. **Nettoyez les gouttières** et les descentes des feuilles avant la saison des pluies.
2. Mettez une **grille** ou un grillage à l'entrée de la descente (il retient les feuilles).
3. Installez un **dispositif de premier lavage** (voir le schéma) : un tube vertical <!-- picto: none -->
   fermé en bas qui se remplit avec la première eau, la plus sale. Quand il est
   plein, le reste passe dans la citerne. **Videz-le** après chaque pluie.
4. Citerne **opaque et couverte** (la lumière fait pousser des algues), avec un **grillage fin** contre
   les moustiques à l'entrée et au trop-plein.
5. Robinet de sortie **quelques centimètres au-dessus du fond** : la boue reste <!-- picto: none -->
   en bas.

Si vous n'avez pas de dispositif : **laissez couler les premières minutes** de chaque pluie <!-- picto: none -->
hors de la citerne. Après plusieurs jours secs, laissez couler plus longtemps.

## 3. Quelle quantité d'eau récupérer

```calculator
id: lluvia-litros
inputs:
  - key: m2
    label: Surface du toit (m², au sol)
    default: 20
    min: 1
    hint: "Mesurez le sol qu'il couvre, pas la pente."
  - key: mm
    label: Pluie (mm)
    default: 10
    min: 1
    hint: "Pluie modérée d'une journée ≈ 5–20 mm."
constants:
  rendimiento: 0.8
formula: m2 * mm * rendimiento
output:
  key: litros
  label: Litres utilisables
  round: down
  unit: L
```

On en perd un peu (~20 %) par éclaboussures, évaporation et premier lavage : c'est le <!-- picto: none -->
rendement de 80 % qu'utilise l'agence de l'eau du Texas.

```calculator
id: lluvia-primer-lavado
inputs:
  - key: m2
    label: Surface du toit (m²)
    default: 20
    min: 1
  - key: l_m2
    label: Litres à dévier par m²
    default: 0.5
    min: 0.4
    step: 0.1
    hint: "0,4–0,8 L/m². Prenez la valeur haute si le toit est sale."
formula: m2 * l_m2
output:
  key: litros
  label: Premier lavage à dévier
  round: up
  unit: L
```

## 4. Avant de la boire

1. Si elle est trouble, laissez-la **reposer** et filtrez-la avec un linge.
2. **Faites-la bouillir** 1 minute ou utilisez de l'**eau de Javel adaptée** à l'eau de boisson : voir
   [Rendre l'eau potable](../agua/potabilizar.md).
3. Pour toute la citerne, avec de l'eau de Javel à **12,5 %** (chlore liquide de piscine,
   sans stabilisant) : **40 ml pour chaque 1.000 L** d'eau qu'elle contient.
   Mélangez et attendez **au moins 2 heures**.
4. Sans désinfection, utilisez-la seulement pour **laver, la chasse d'eau ou arroser** <!-- picto: none -->
   des plantes qui ne se mangent pas crues.

## 5. Entretien

| Chaque… | Faites |
|---|---|
| Pluie | Vider le dispositif de premier lavage |
| Mois | Vérifier les grillages et le couvercle ; pas de larves de moustique |
| Saison | Nettoyer les gouttières et les grilles |
| 2–3 ans | Retirer la boue du fond |

## ⚠️ À ne pas faire

- Boire de l'eau de pluie **sans la faire bouillir ou la désinfecter**.
- Récupérer après un **incendie** proche avec de la cendre sur le toit :
  déconnectez la descente et laissez la **première pluie** (ou un lavage du
  toit) s'écouler au sol. Si de la cendre est déjà entrée, videz et nettoyez la citerne.
- Récupérer sur des toits en amiante **cassé ou poncé**.
- Utiliser du chlore de piscine **stabilisé** (avec acide cyanurique) ni des pastilles de
  piscine.
- **Entrer** dans la citerne pour la nettoyer : l'air manque.
- Raccorder la citerne aux canalisations d'eau du réseau.

Plus : [Stocker de l'eau](../agua/almacenar-agua.md) ·
[Quelle quantité d'eau stocker](../agua/cuanta-guardar.md) ·
[Filtre fait maison](../agua/filtro-casero.md).

➕ Plus d'infos dans Packs : *Appropedia*.
