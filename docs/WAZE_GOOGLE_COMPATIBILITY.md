# Waze : compatibilité BYD sans Google Play Services

L'option **Compatibilité BYD sans Google Play Services** est proposée dans les
patchers Android et Windows, désactivée par défaut. Elle accepte uniquement le
bundle original Waze **5.25.5.0 / 1030738** dont le SHA-256 de `base.apk` est
`c06f037edcd02dea627270109d1a1bfebc702acb11879afd5cb6deb0a4a77f98`.
Le moteur refuse une autre source avant de créer ou supprimer le dossier de
sortie. Les réglages EV/CCS2 et microphone restent indépendants.

Le GPS Android natif fait déjà partie du profil 5.25.5.0, même sans cocher
cette option : voir [le contrat GPS](WAZE_NATIVE_LOCATION.md).

## Effets précis

- Le chargement de l'identifiant publicitaire Google renvoie le résultat
  indisponible déjà prévu par Waze. Ses appelants renvoient alors aucun
  identifiant et indiquent que le suivi publicitaire est limité. L'autre
  branche de cette coroutine, qui charge les ressources de Waze, est conservée.
- Le démarrage saute le bloc complet de résolution Firebase Messaging,
  acquisition du jeton et ajout du listener. Le manifeste ne déclare plus les
  registrars Messaging et ancien IID, ni leurs trois services/receiver de
  réception distante. Les notifications push Firebase sont indisponibles.
- L'entrée dans l'état de connexion Google conserve l'entrée d'état habituelle,
  puis appelle le chemin d'annulation de Waze. Celui-ci revient à l'état
  précédent admissible ou propage l'annulation. Il ne demande aucun identifiant
  Google et ne signale aucun faux succès. Le bouton éventuel n'est pas masqué.
- Le fournisseur Block Store Google renvoie indisponible. Les gardes existantes
  du dépôt de credentials restent en place, avec son délégué local ; la sauvegarde
  et restauration Google des credentials sont indisponibles. Les deux composants
  natifs de connexion Google du manifeste sont également retirés.

Firebase partagé, Remote Config, Installations, les comptes Waze ordinaires et
les contrats serveur ne sont pas supprimés. App Check/Play Integrity est conservé
sans fabriquer de jeton. Des bibliothèques Google restent dans l'APK ; cette
option ne signifie pas que tous les services Google ont été retirés. Une fonction
exigeant une validation côté serveur peut toujours être refusée sur un Android
sans Google Play Services.

## Garanties de modification

Le moteur exige le hash de la base originale et de ses trois DEX avant les
modifications. Quatre corps de méthodes, leurs déclarations, prototypes et
registres sont vérifiés avant les quatre substitutions de taille constante :

| DEX | Méthode | Offset modifié | Contrat |
| --- | --- | --- | --- |
| classes5 | `com.waze.lu.invokeSuspend(Object)` | `0x35e0be` | Résultat AdsID nullable ; ressources préservées |
| classes5 | `com.waze.lv.c(lv, Continuation)` | `0x35e7a6` | Saut du bloc FCM vers `0x35e814` ; initialisation poursuivie |
| classes5 | `com.waze.authentication.ai.a()` | `0x3b1834` | Client Block Store nullable |
| classes7 | `com.waze.uid.state_impl.b.n.f(event)` | `0x50a132` | Entrée d'état puis annulation, sans authentification |

La factory Koin FirebaseMessaging reste enregistrée mais paresseuse. Le seul
appel applicatif qui la résolvait est dans le bloc supprimé ; elle ne renvoie
pas un faux objet ou un objet null non prévu par Koin. Une recherche statique
sur les dix DEX originaux n'a trouvé aucun autre appel applicatif à
FirebaseMessaging/FirebaseInstanceId. Les appels internes des SDK restent
présents mais leurs points d'initialisation supprimés ne les lancent plus.
Les appels par réflexion ou code chargé dynamiquement ne sont pas couverts par
cette recherche.

Le manifeste est réécrit en supprimant uniquement ces sept sous-arbres. Ses
indices de chaînes/ressources et les autres attributs restent identiques.
Le réassemblage réutilise le writer APK aligné déjà employé pour ABRP : quatre
octets pour les entrées stockées, 4096 pour les bibliothèques natives. Les
signatures de la base et de tous les splits sont ensuite générées avec le même
certificat local. Option décochée, le pipeline précédent reste inchangé.

## Preuves et limites

Les analyses REA du binaire original sont conservées dans
`app/build/waze-no-gms/`. Références principales :

- AdsID : `ev_8d2178d4c5d9b02872718b25ffefddbb6ac5e4b21d99ead3b3bed1f8e99b1018`
  (`lu-invokeSuspend.json`). Fournisseur Block Store nullable :
  `ev_76bb947e276efa0373030f5c269b8906f9038b974656826d3148d5f617c571c8`.
- FCM : `lv-c.json` (repli smali explicite),
  `ev_06321fcbad4fd2c5ba125f02797a5cc05503b4de6e1d85bd8f568e06451bdeb6`
  pour le module Koin. Le gros rendu Java de ce module est tronqué ; l'identité
  de factory a été contrôlée sur les instructions DEX autour de `0x19378c`.
- Annulation : `ev_c3af956945c7787cb5192e7547445a19fa1a00469f33e4bb5e5bef0cfd06073a`
  et `ev_487584f54d07522e56d1aad3b8f0d573e4909ed7d7a6238c5cddcdfa88e165db`.

Les tests indépendants font produire les huit combinaisons EV/microphone/sans
GMS, comparent toutes les entrées APK, vérifient les contrats DEX et le manifeste,
et rejettent le rétablissement de chacun des quatre anciens points d'entrée.
Voir [les commandes de validation](../tests/waze/README.md).

Ces vérifications ne prouvent pas le lancement complet ni la navigation dans
une BYD. Les essais VM précédents échouent aussi avec l'original dans la
bibliothèque graphique native Godot ; cette option ne prétend pas corriger ce
crash. La connexion, le guidage réel et la réception GPS doivent être validés
sur le véhicule.


La vérification finale du 19 octobre 2026 utilise les distributions release
figées : huit bundles signés sous Linux, la combinaison maximale et les menus
sous Windows, puis ART Android 10 arm64 sans rejet. Dans la VM sans GMS, les
28 APK du nouveau bundle sont installés avec identité vérifiée ; Waze atteint
`NativeManager` et `MainScreenVisible`, sans erreur Java ni tentative AdsID/FCM
observée dans cette fenêtre. Le rendu reste bloqué par `EGL_BAD_CONFIG` et
`EGL_BAD_MATCH` : ce résultat ne valide pas un lancement utilisable. Play
Integrity est encore tenté, conformément au périmètre conservé. Les rapports
sont dans `app/build/waze-no-gms/final-verification.json` et
`app/build/waze-no-gms/vm-launch/runtime-report.json`. L'APK de test reste
installé et arrêté dans la VM ; la clé de test n'est pas distribuée.


Un essai ulterieur utilise la [VM Windows Android 15](WAZE_VM.md), avec WHPX,
GLES 3.1 et un traducteur ARM64 plus recent. Le meme bundle patche y affiche
l'accueil, y compris apres demarrage a froid, sans GMS installe pour utilisateur 0.
Cela corrige le blocage de rendu de l'ancien environnement. L'inscription et la
navigation ne sont pas validees : refus Firebase 403 et erreur d'inscription
native sont observes aussi avec le temoin re-signe. Les observations restent
distinctes, sans preuve de causalite entre les deux.
