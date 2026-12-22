# Préchargement Waze en arrière-plan — prototype

État au 23 octobre 2026 : prototype isolé pour Waze 5.25.5.0, installé sur la
voiture pour un essai. Aucune option de production du patcher, APK release du
patcher ou archive Windows n’a été modifiée par ce prototype.

L’objectif est de préparer Waze silencieusement au réveil du véhicule. Le relevé
précédent a montré que BYD arrête les applications, puis en relance certaines.
Le prototype ne prétend donc pas conserver le même processus pendant la veille.

## Comportement

- Un receiver non exporté écoute `BOOT_COMPLETED`, y compris le broadcast BYD
  `from_quickboot` observé dans le firmware. Aucun démarrage d’Activity n’est
  demandé par le receiver ou le service temporaire.
- L’option reste désactivée par défaut. Un marqueur privé a été explicitement
  activé uniquement pour les essais sur VM et sur cette installation de Waze
  déjà configurée. Aucun critère générique de fin de configuration utilisateur
  n’a été établi ; ne pas activer le mode sur toutes les nouvelles installations.
- Le service appelle l’initialiseur commun existant de l’Application, partagé
  avec Android Auto, sans simuler une connexion Android Auto.
- Dès que le moteur atteint ONLINE, le coordinateur de visibilité existant
  recalcule l’état réel des écrans. L’ouverture manuelle et la projection
  conservent leurs propres états ; le prototype ne force pas un faux arrière-plan.
- Le service temporaire vérifie que WazeAppService est effectivement au premier
  plan avant de lui passer le relais. Il cesse d’attendre après 45 secondes.
  Ce délai ne termine pas l’initialisation possédée par Waze et ne constitue pas
  une limite de consommation du moteur.
- Le service temporaire utilise le type LOCATION quand les conditions sont
  remplies, SHORT_SERVICE uniquement pour promouvoir puis rejeter proprement une
  demande non éligible. Ce dernier chemin ne lance aucun moteur ou autre service.
- FINE est nécessaire. BACKGROUND_LOCATION est également nécessaire à partir
  d’Android 11 ; Android 10 utilise le service de localisation au premier plan.
  Aucune permission n’a été accordée ou modifiée pour cet essai.

La récupération originale d’une ancienne tâche comportant plusieurs activités
est différée jusqu’à la création réelle d’une Activity. La condition, la cible,
les flags et la sortie restent conservés. Un démarrage par service seul ne
déclenche plus cette récupération visuelle.

## Vérifications

Les sources, outils et preuves se trouvent dans
`app/build/waze-idle/background-warmup/`. Le DEX original est réécrit avec
dexlib2 ; un helper séparé est ajouté dans classes11.dex. Les contrôles portent
sur trois méthodes modifiées, quatre appels insérés et les 53 621 autres
méthodes conservées. Le correctif existant du réveil du RenderThread est conservé.

Les contrôles passent : compilation Java/D8, six tests du manifeste, 24 cas du
gate de permissions, intégrité des 11 DEX, comparaison des autres contenus ZIP,
signatures v2/v3 et alignement. L’acceptation par l’installateur Android est
vérifiée ; la seule lecture aapt2 avait laissé passer une première erreur
de chaîne brute du manifeste, corrigée avant installation réussie.

Les essais VM non armé et armé ont duré une minute, sans fenêtre Waze ni crash.
Un véritable redémarrage de la VM a ensuite lancé le receiver BOOT et préparé le
moteur, avec relais vers WazeAppService, en environ 1,9 seconde après la demande.
L’accueil Android est resté affiché. Le dossier de preuve `runtime/real_boot_v3`
porte un nom historique : son APK vérifié est bien la révision v4.

Sur la voiture, le moteur a atteint ONLINE et terminé son initialisation en
environ 1,6 seconde, sans Activity Waze observée. Le service réel était au
premier plan, le service temporaire arrêté. Les données et les trois splits
installés sont conservés ; l’APK séparé d’instrumentation a été retiré après
l’essai. L’instrumentation peut arrêter le processus en se terminant : le
marqueur est conservé pour tester le prochain réveil réel du véhicule.

Un échantillon CPU de cinq secondes sur la voiture indique environ 9,5 % d’un
cœur. C’est un relevé court, sans comparaison simultanée ; il ne démontre pas
une réduction de consommation. Le GPU n’a pas été mesuré. Le préchargement
complet ne signifie pas consommation nulle ou carte déjà dessinée.

Le cycle véhicule suivant a confirmé la relance silencieuse : BYD a arrêté le
processus 4794 à 21:53:26, puis lancé le processus 10265 par BootReceiver à
21:54:13, avec le même identifiant de boot Android. WazeAppService était au
premier plan et l’accueil BYD toujours affiché ; aucun événement d’Activity Waze
ou crash/ANR n’a été observé. Les traces détaillées du helper manquent pour ce
cycle : son délai d’initialisation n’est donc pas mesuré. Le CPU hors
instrumentation était d’environ 7,34 % d’un cœur sur 10,63 secondes, sans mesure
GPU ni comparaison appariée. Preuves : `runtime/vehicle-cycle/`.

L’ouverture manuelle suivante a réutilisé le même processus 10265 et affiché
MainActivity. L’utilisateur rapporte un démarrage sensiblement rapide. Android
enregistre 4 400 ms pour le lancement de MainActivity ; ce chiffre ne mesure pas
la disponibilité complète de la carte et ne possède pas de référence froide
appariée. scrcpy était actif pendant cet essai. Preuve : `manual-open.json`.

## Validation restante

Le cycle arrêt/veille/réveil et la relance sans fenêtre sont vérifiés pour cet
essai, ainsi que la réutilisation du processus lors de l’ouverture manuelle.
Vérifier ensuite la consommation sur une durée plus longue, mesurer le gain
à l’ouverture avec une référence comparable et contrôler le cluster.
Les erreurs tardives, la récupération d’une tâche restaurée, les courses avec
ouverture manuelle et la sortie explicite n’ont pas toutes été exercées.

Les restrictions de connexion de la VM empêchent de conclure sur sa carte et son
GPS. Le test moteur seul ne démontre pas le gain à l’ouverture de la carte réelle.
L’arrêt explicite et l’extinction native pour inactivité ne sont pas supprimés.

## Artefact pilote initial et complément

Le prototype de réduction des réveils du rendu a ensuite été installé par-dessus
la révision ci-dessous. Il conserve le manifeste et les helpers de préchargement
identiques. Voir `WAZE_QUIET_BACKGROUND.md` pour l’artefact actuellement installé
et sa validation encore en cours.

- APK voiture : `background-warmup-car-v4.apk`, SHA-256
  `9e4bb1798d64e17abbd7fde2d6eea73ca34104b1f0bf1714c1adee6cc0fe89bb`.
- Certificat de signature : même certificat que l’installation précédente.
- APK VM : `background-warmup-vm-v4.apk`, SHA-256
  `c8a4e536e3e715785acbc6c40ed353c20c1ffb32baf434c21fa7adde6c2251c5`.
- Retour arrière possible avec l’ancien `base-service-retain.apk` et sa même
  signature, en mise à jour conservant les splits et les données. Ne pas
  désinstaller Waze pour revenir en arrière.

L’intégration dans le patcher et son interface reste à réaliser après validation
du cycle véhicule et du mode d’activation sur une installation déjà configurée.
