# Politique de confidentialité — MonOrb

Dernière mise à jour : 21 décembre 2026.

MonOrb est une application Android qui affiche une capsule
d'informations (le Monocle) et un panneau (le Board) par-dessus les
autres applications. Elle fonctionne sans compte, sans publicité et
sans outil de mesure d'audience.

## Ce que MonOrb ne collecte pas

- Aucune donnée n'est envoyée à l'auteur de l'application.
- Aucun analytics, aucun traqueur, aucun identifiant publicitaire.
- Le service d'accessibilité ne lit ni le contenu de l'écran, ni
  les notifications, ni les saisies au clavier. Il sert uniquement à
  afficher le Monocle et le Board et à détecter les changements de
  fenêtre (placement, plein écran, fermeture du Board).
  Configuration : `canRetrieveWindowContent=false`, seul événement
  écouté `typeWindowStateChanged`.

## Données lues sur l'appareil

- **Calendrier** (autorisation optionnelle, lecture seule) : le titre
  et l'heure du prochain rendez-vous, affichés dans le Board et
  stockés localement dans les préférences de l'application. Rien
  n'est modifié ni transmis. Sans l'autorisation, aucun rendez-vous
  n'est lu ni affiché.
- **Signal mobile** (autorisation téléphone optionnelle) : le niveau
  de réception, pour l'arc réseau. Aucun numéro, aucun identifiant
  d'abonné ou d'appareil n'est lu.
- **Batterie, sonnerie, Ne pas déranger, Wi-Fi** : états du système
  lus localement pour l'affichage.

## Données envoyées à un tiers : la météo

La météo vient d'[Open-Meteo](https://open-meteo.com). La ville est
choisie à la main dans les réglages ; MonOrb n'utilise aucune
localisation GPS et ne demande aucune autorisation de localisation.

- La recherche de ville envoie le nom tapé à
  `geocoding-api.open-meteo.com`.
- La prévision envoie les coordonnées de la ville choisie à
  `api.open-meteo.com`.

Aucune autre donnée ne quitte l'appareil.

## Stockage local et sauvegarde

Les réglages et caches (météo, prochain rendez-vous, diagnostic)
vivent dans les préférences privées de l'application. Le fichier de
préférences est exclu de la sauvegarde automatique Android et du
transfert entre appareils : les réglages ne sont donc pas restaurés
par la sauvegarde système. L'export de réglages, déclenché par
l'utilisateur, produit un fichier JSON sans diagnostic, sans
rendez-vous, sans météo ni ville.

## Autorisations

Chaque autorisation est indépendante, visible dans l'application
(page Autorisations) avec son état et le moyen de l'accorder ou de
la révoquer dans les réglages système. Refuser une autorisation ne
désactive que la fonction concernée.

## Contact

Via les [issues du dépôt GitHub](https://github.com/guyllheaume/MonOrb/issues) du projet.
