---
id: usar_offark-mensajes-sin-red
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Messages sans réseau (OffArk)
tags: [OffArk, aide, messages, QR, sans couverture, Bluetooth, mesh, réseau mesh, relais, chiffrement, Je vais bien, SOS, utiliser l'app, réseau entre téléphones]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (consulté en 2026) : la portée réelle dépend de l'environnement et de l'appareil"
  - "Reticulum / LXMF — format des messages sur papier (lxm://), spécification publique (consulté en 2026)"
card:
  - "**Avant** : ajoutez-vous comme contacts en personne (Mon QR de contact)"
  - "Lisez à voix haute le **code de vérification** : il doit être identique"
  - "Sans réseau : **Écrire** → Créer le QR → faites-le **photographier**"
  - "Un message pour quelqu'un d'autre : **portez-le** et montrez-lui le QR"
---

# ✉️ Messages sans réseau

Sans couverture ni internet, OffArk peut faire passer des messages **de téléphone en téléphone**. <!-- picto: phone -->
Ils sont **chiffrés** : seule la personne destinataire peut les lire.

🧰 [Ouvrir Messages](tool:mensajes)

## 1. Avant : ajoutez-vous comme contacts

Faites-le **en personne**, dès maintenant, avec la famille et les voisins.

1. **Outils → Messages → Mon QR de contact**. Montrez-le à l'autre personne.
2. L'autre touche **Ajouter un contact** et le photographie.
3. Lisez à voix haute le **code de vérification** : il doit être identique.
   S'il ne l'est pas, ne l'enregistrez pas.
4. Recommencez dans l'autre sens.

## 2. Messages par QR

1. **Écrire**, ou les boutons rapides **Je vais bien** et **SOS avec position**.
2. Choisissez le contact → **Créer le QR**. Un QR s'affiche en plein écran. <!-- picto: none -->
3. L'autre personne : **Messages → Photo d'un QR** (ou l'appareil photo du téléphone).
4. Vous pouvez aussi **Enregistrer l'image** ou **Partager sous forme de texte** et
   le montrer, l'imprimer ou le transmettre comme vous pouvez.

Si un message **pour une autre personne** vous parvient, il reste dans **Portés pour <!-- picto: none -->
d'autres**. Vous ne pouvez pas le lire. Montrez le QR à son destinataire ou à quelqu'un
qui va dans sa direction : ainsi le message **saute de main en main**.

## 3. Le réseau entre téléphones automatique

Avec le **réseau entre téléphones** activé, les téléphones avec OffArk se transmettent les messages
**tout seuls par Bluetooth**, sans réseau ni wifi. Quand vous croisez un autre OffArk (à quelques
mètres, environ 10–30 m selon l'endroit), les téléphones se connectent quelques secondes et
s'échangent ce qui manque à l'autre. Le message va de poche en poche jusqu'à ce
que quelqu'un croise son destinataire.

1. **Messages → Activer le réseau entre téléphones** et accordez les autorisations.
2. En écrivant, touchez **Envoyer de téléphone en téléphone** (ou **Par QR (sans le réseau)**).
3. Suivez-le dans **Envoyés** : 🤝 quelqu'un le porte · 🔁 dans environ N téléphones · <!-- picto: phone -->
   ✅ remis.

Comment l'activer, empêcher le téléphone de la fermer, la batterie et le tableau d'annonces : <!-- picto: none -->
[Réseau entre téléphones et tableau d'annonces](red-mesh.md).

**Confidentialité :** la personne qui porte votre message **ne peut pas le lire** ni savoir qui <!-- picto: none -->
l'envoie. Un appareil proche peut seulement remarquer qu'« il y a un OffArk à proximité ». Le
compteur 🔁 ne dit ni qui ni où.

Les QR continuent de fonctionner en toutes circonstances comme **plan B**.

## ⚠️ À ne pas faire

- N'ajoutez pas un contact si le code de vérification **n'est pas identique**.
- Ne comptez pas sur une arrivée rapide : cela peut prendre des heures ou des jours. Convenez
  aussi d'un [point de rendez-vous](../mi_plan/puntos-encuentro.md).
- N'écrivez pas de données que vous ne voudriez pas voir arriver à d'autres si on vous vole le téléphone
  déverrouillé. Mettez-y un [PIN](proteger-mis-datos.md).

Voir aussi : [SOS et signaux de détresse](../senales/sos-y-senales.md) · [Plan familial](../mi_plan/plan-familiar.md)
