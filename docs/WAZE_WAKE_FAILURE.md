# Waze : absence de fenêtre après réveil BYD

24 octobre 2026. Signalement concernant l’APK autonome
`Waze-5.25.5.0-BYD-retained-pause-v4-complet.apk`, SHA-256
`ee7ebc80c402542d372be43ac7c78ffcd5b8485d20e26e5b44c7f698ddab0ffe`.

Après arrêt et remise en route du véhicule, toucher l’icône n’affiche aucune
fenêtre. Forcer l’arrêt de Waze, puis le rouvrir rétablit son fonctionnement,
sans effacer les données. L’usage de Dashcast chez les personnes touchées est
inconnu. Aucun journal d’une voiture bloquée n’a encore été reçu.

## Ce qui est établi

La rétention/pause est active par défaut. Le préchargement par BootReceiver
exige séparément le marqueur privé `byd_waze_warmup/armed`, désactivé par défaut
sur une nouvelle installation. Ce marqueur avait été activé explicitement
sur la voiture de référence et la VM. Sa non-activation explique l’absence de
préparation automatique, sans démontrer la cause d’un échec d’ouverture manuelle.

L’audit du code et de l’APK repère deux chemins à observer : la récupération
différée d’une ancienne tâche, qui redémarre volontairement le processus, et
l’initialiseur partagé par les lancements visibles et en arrière-plan. Leur
présence ne prouve pas qu’ils causent le signalement.

## Essais effectués

VM Android 15 avec traduction ARM64, utilisateur de test isolé 11, sans Google
Play Services. Les données des utilisateurs existants ont été conservées.

- Lancement initial : configuration Waze visible.
- Tâche comportant MainActivity et LocationPermissionActivity, processus arrêté
  par `am kill` en arrière-plan et relancé par WazeAppService : récupération
  différée observée, sortie volontaire puis nouveau processus, moteur ONLINE
  et écran de configuration de nouveau visible.
- Tâche déplacée sur un écran secondaire temporaire : un lancement ADB sans
  écran explicite réutilise cet écran. Le véritable clic sur l’icône depuis le
  lanceur de l’écran principal replace correctement Waze sur l’écran principal.
  Le lancement ADB seul ne reproduit donc pas le geste utilisateur.

L’écran secondaire temporaire a été retiré et l’utilisateur principal de la VM
restauré. Ces essais ne reproduisent pas l’échec observé dans les voitures ;
ils ne valident pas une navigation réelle ou un cycle Dashcast/BYD.
Preuves locales : `app/build/waze-idle/wake-failure/`.

## Prochaine preuve nécessaire

Sur une voiture touchée, relever l’état pendant l’échec **avant** de forcer
l’arrêt, puis après récupération. Le collecteur en lecture seule se trouve dans
`tools/waze-performance/Collect-WazeResume.ps1` ; son README donne les commandes.
Il relève les événements d’initialisation/récupération, les tâches et écrans,
la fenêtre active et les crashs attribués à Waze. Un journal de crash vide
n’exclut pas une attente bloquée.

Tests de syntaxe et de filtrage : Windows PowerShell 5.1 réussis. Exécution
réelle du collecteur sur la VM, serveur ADB privé 5041 : rapport complet,
code de sortie 0. Une copie des scripts est dans Téléchargements/Diagnostic-Waze.

Ces premiers essais n’ont pas justifié de correctif de reprise : aucune cause
n’est encore confirmée sur une voiture affectée.

## Diagnostic par clé USB, sans ADB

L’accès ADB à une voiture touchée n’étant pas disponible, une variante de
diagnostic distincte est maintenant fournie :
`Waze/output/Waze-5.25.5.0-BYD-diagnostic-USB.apk`, SHA-256
`b8904d0de625d70c30ab844cab61259a49faa62e27a9c1b5b24b9062a305fbfb`.
Une copie et `Mode-emploi-diagnostic-Waze.txt` sont dans Téléchargements Windows.
Installer en mise à jour sans désinstaller Waze ni effacer ses données.

L’entrée « Diagnostic Waze » fonctionne dans un processus distinct avec une
Application Android simple ; la factory originale reste utilisée par Waze.
Deux appels d’observation alimentent un historique privé borné. Une requête
locale à la demande relève la pile Java du thread principal sans utiliser sa
boucle UI. Les deux extrémités vérifient l’UID. Aucun polling, réveil automatique,
arrêt forcé ou changement du guidage/préchargement n’est ajouté.

Au prochain blocage, ouvrir cette entrée, actualiser et enregistrer le rapport
**avant** de forcer l’arrêt, puis copier le JSON depuis
Téléchargements/Waze-diagnostic sur USB. Si le diagnostic ne s’ouvre pas non plus,
forcer l’arrêt puis l’ouvrir pour exporter l’historique encore disponible.
Les données de compte, coordonnées GPS et itinéraires ne sont pas collectés.

Validation VM Android 15 : processus de diagnostic utilisant
`android.app.Application`, export MediaStore réussi ; pendant un blocage
volontaire et borné du thread principal, interface indépendante affichée en
477 ms et rapport contenant la pile CountDownLatch de la sonde. Le lancement
Waze normal atteint MainActivity sans crash observé. Les tests du manifeste
passent ; onze DEX originaux et les dix bibliothèques natives sont inchangés,
deux méthodes du douzième DEX reçoivent les seuls appels d’observation.
Les payloads applicatifs des APK VM et voiture sont identiques ; signatures
et alignement 16 Kio vérifiés.

Limites : aucun essai de cette variante sur une voiture touchée, ni validation
de navigation réelle. Un processus entièrement suspendu par Android ne répond
pas à la requête locale ; son historique reste exportable. Ce cas a été observé
avec le freezer Android 15 de la VM, sans démontrer la cause sur BYD Android 10.
L’OS a également relancé séparément BootReceiver après sortie de l’état arrêté ;
on ne prétend pas que l’ouverture du diagnostic interdit toute relance système.

Cette variante sert à identifier la cause ; aucun correctif de reprise n’est
encore revendiqué. L’APK stable `v4-complet.apk` reste inchangé.
Sources et construction : `tools/waze-usb-diagnostic/`. Preuves locales :
`app/build/waze-idle/usb-diagnostic-runtime/final-runtime-verification.json`.
