---
id: usar_offark-red-mesh
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Réseau entre téléphones et annonces proches (OffArk)
tags: [OffArk, aide, réseau mesh, mesh, Bluetooth, messages, relais, annonces proches, tableau d'annonces, annonces, arrière-plan, notification, batterie, mode économie, utiliser l'app, réseau entre téléphones]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (consulté en 2026) : la portée réelle dépend de l'environnement et de l'appareil"
  - "OffArk — écrans Réseau entre téléphones et Annonces proches : textes de l'app elle-même (2026)"
card:
  - "**Messages → Activer le réseau entre téléphones** : les messages voyagent tout seuls par Bluetooth"
  - "Laissez la **notification fixe** : sans elle, Android arrête le réseau entre téléphones"
  - "Retirez la **restriction de batterie** pour OffArk (une seule fois)"
  - "**Annonces proches** : annonces publiques à proximité ; rien sur votre maison ni vos caches"
---

# 📶 Réseau entre téléphones et annonces proches

Avec le **réseau entre téléphones** activé, votre téléphone passe des messages à d'autres téléphones avec
OffArk qui sont proches (environ **10–30 m**), par **Bluetooth**, sans internet ni
couverture. Chaque message **saute de poche en poche** jusqu'à arriver à sa
personne.

🧰 [Ouvrir Messages](tool:mensajes)

## 1. L'activer

1. Ouvrez **Messages** (ou la carte **Messages · réseau entre téléphones** de l'Accueil) → <!-- picto: none -->
   **Activer le réseau entre téléphones**.
2. Accordez les autorisations : **Appareils à proximité** (Bluetooth) et notifications.
   Les anciens téléphones demandent la **localisation** : elle sert seulement à trouver les
   téléphones proches, jamais à savoir où vous êtes.
3. Vous verrez une **notification fixe**, « OffArk : réseau entre téléphones actif ». Ne la retirez pas : c'est
   elle qui permet au réseau entre téléphones de fonctionner écran éteint.

## 2. Empêcher le téléphone de la fermer

Beaucoup de téléphones ferment les applis en arrière-plan. Faites-le **une seule fois** :
**Réglages du réseau entre téléphones → Batterie : pour que le téléphone ne la ferme pas**. L'app vous indique
les étapes pour votre marque (Samsung, Xiaomi, Huawei, Oppo…).

🧰 [Batterie du réseau entre téléphones](tool:mensajes?v=mesh-battery) <!-- picto: battery -->

| Mode | Comment il fonctionne |
|---|---|
| **Normal** (recommandé) | Il écoute toujours un peu. Il trouve des téléphones en quelques secondes, même dans la poche |
| **Économie** | Il écoute 10 secondes toutes les 5 minutes. Consomme moins ; les messages mettent plus de temps |

Plus d'astuces : [Économiser la batterie avec OffArk](bateria-con-offark.md). <!-- picto: none -->

## 3. Envoyer et suivre un message

Écrivez le message → **Envoyer de téléphone en téléphone**. Il ne voyage que lorsqu'un
téléphone avec OffArk s'approche. Suivez-le dans **Envoyés** :

| Icône | Signifie |
|---|---|
| 📤 | En attente qu'un téléphone le porte |
| 🤝 | **Quelqu'un le porte** : vous l'avez passé à un autre téléphone |
| 🔁 | **Il est dans environ N téléphones** (estimation approximative) |
| ✅ | **Remis** : le destinataire l'a ouvert. Les autres effacent leur copie |
| ⌛ | Expiré sans être arrivé |

La personne qui porte votre message **ne peut pas le lire** ni savoir qui l'envoie. Les <!-- picto: phone -->
**accusés de réception** et le **compteur de copies** peuvent être désactivés dans **Réglages du réseau entre téléphones**. Il faut d'abord être contacts : [Messages sans réseau](mensajes-sin-red.md).

## 4. Annonces proches

**Outils → Annonces proches** : annonces **publiques** et courtes qui sautent de téléphone
en téléphone (eau, nourriture, danger, recherche, besoin d'aide, j'offre…).

🧰 [Ouvrir Annonces proches](tool:tablon)

- **Nouvelle annonce** : jusqu'à 280 caractères. Elle dure quelques jours (2 par défaut, 7 au
  maximum). Le lieu est **approximatif (~100 m)**, exact ou absent.
- **N'importe qui** avec OffArk à proximité peut la lire et elle est **signée** : vos
  contacts sauront que c'est vous.
- **Supprimer mon annonce** envoie un ordre de suppression, mais quelqu'un a peut-être déjà
  pu la lire. **Masquer cet auteur** retire ses annonces de votre téléphone.

## ⚠️ À ne pas faire

- Ne publiez pas dans les annonces proches **votre maison ni vos caches** : il est public.
- Ne comptez pas sur une arrivée rapide : cela peut prendre des heures ou des jours. Convenez
  aussi d'un [point de rendez-vous](../mi_plan/puntos-encuentro.md).
- Ne retirez pas la notification fixe ni l'autorisation Bluetooth si vous voulez
  recevoir.
