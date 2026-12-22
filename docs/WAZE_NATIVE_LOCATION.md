# Waze 5.25.5.0 : GPS Android et paramètres de localisation sans GMS

Ce correctif est automatique pour **l’original exact 5.25.5.0 / 1030738** fourni dans le dossier Waze. Il s’applique avec chacune des quatre combinaisons CCS2 / retrait du micro. Les autres profils Waze gardent leur comportement et leurs tables binaires précédents.

Il conserve le fournisseur GPS Android déjà présent dans cette version de Waze et remplace ses deux contrôles de paramètres de localisation Google. Il ne supprime pas toutes les intégrations Google de Waze et ne modifie pas l’authentification, FCM, les publicités ou l’attestation.

## Identité et preuves

APK de base original SHA-256 : `c06f037edcd02dea627270109d1a1bfebc702acb11879afd5cb6deb0a4a77f98`.

Les preuves statiques REA conservées dans `app/build/waze-native-location/` et `app/build/waze-google/` établissent :

| Point | Observation | Preuve REA |
| --- | --- | --- |
| Fournisseur mobile | `com.waze.location.ai.a()` obtient l’interface `bs` par injection, conserve l’instance et son cycle de vie | `ev_d383392c7ce391c5c2420b6d043263d469aa714a2c06ab79df6f08a4d1ad4cae` |
| GPS Android | `com.waze.ch.a.a.start()` conserve les permissions et utilise `LocationManager.requestLocationUpdates("network", ...)` puis `("gps", ...)` | `ev_f7f90f7aedf2d2a054337a0669bab869b4b46b7c1a38f87efaa1c934a4611cdb` |
| Ancien contrôle | `com.waze.location.z.c(Context, Continuation)` attend un contrôle de paramètres Google et renvoie un objet `m` | `ev_6e80f49b84c7c4d88f0757991bbfa1497a6c349b6045190877e25b6e5705b318` |
| Écran de permission | `com.waze.location.as.invokeSuspend()` contient à la fois une action Android `LOCATION_SOURCE_SETTINGS` et une requête Google | `ev_d56c39b4c9b39a396955d8b98896a6ace33b26370b322883a4b3cb9ae40037aa` |

Le DEX confirme la liaison : `com.waze.map.gg.invoke()` enregistre l’interface `bs` (`const-class` à `0x1dae72`) avec la fabrique `new com.waze.mobile.b(1)` (`0x1dae4c`). Dans `mobile.b.invoke()`, le cas `1` rejoint `0x1dff60` et construit `com.waze.ch.a.a`. REA n’a pas généré de corps Java pour cette méthode synthétique (`ev_9d2aa4b543b94cc9aea2900e59e520223fd02027d2db235912ecc5ff3c6a9781`) ; la conclusion s’appuie donc sur les instructions DEX originales, conservées dans `classes7.dex.txt` et `provider-binding.txt`, et non sur un corps Java absent. Aucun appel `FusedLocationProvider` n’a été trouvé dans les méthodes applicatives Waze examinées dans les dix DEX ; cela n’affirme pas l’absence de toute bibliothèque Google de localisation dans le paquet.

## Modifications binaires

`WazeNativeLocationPatch` est appelé avant les modifications de disposition. L’identité SHA-256 de l’APK et des trois DEX est vérifiée par le profil 5.25.5.0. Les méthodes concernées sont également vérifiées par leur signature complète, leur déclaration `method_id -> code_off`, leur nombre de registres et le SHA-256 de tout leur corps d’instructions et en-tête.

Seuls trois petits blocs de `classes6.dex` changent :

1. À `0x3514ec`, le début de la requête Google est remplacé par les contrôles Android existants : `z.d(context)` vérifie `ACCESS_FINE_LOCATION`, puis `z.e(context)` vérifie `LocationManager.isProviderEnabled("gps")`. Le résultat reste exactement l’objet attendu : `m(permissionFine && gpsEnabled, null)`. Un gestionnaire de localisation absent donne `false`. Le registre `v7` contient le vrai `Context` fourni par l’appelant. Les paramètres coroutine, le prologue et le type de retour ne changent pas ; le résultat peut être renvoyé immédiatement sans suspension.
2. À `0x3515a0`, la seconde entrée de la table d’exceptions est étendue pour couvrir ces contrôles synchrones, avec le même gestionnaire `catch-all` à `0x3514ac`, qui produit `m(false, null)`. Le DEX original découpe le `try` Java autour de la suspension : le texte décompilé seul ne permettait pas de voir cette frontière. Le nouveau début est `0x3514ec`, la fin reste `0x351592` ; le gestionnaire est hors de cette plage.
3. À `0x353a4c`, l’action qui lançait la résolution Google rejoint le bloc Android existant à `0x353a22`. Celui-ci recharge l’Activity, construit l’Intent `android.settings.LOCATION_SOURCE_SETTINGS`, ouvre les réglages puis rejoint le retour d’origine. Le rafraîchissement dans `onStart()` et la demande de permission Android restent inchangés.

Le GPS éteint n’est jamais déclaré activé et une permission refusée n’est pas contournée. Le démarrage, l’arrêt et les callbacks du vrai fournisseur Android ne sont pas remplacés. Le fournisseur `network` Android est conservé comme complément éventuel ; sa disponibilité dépend du système BYD.

Les tailles des DEX, leurs tables de références et les entrées/alignment du ZIP ne changent pas. Le moteur répare les sommes DEX et CRC APK, puis utilise le processus de signature existant. Les instructions Google devenues inaccessibles restent dans le DEX ; les bibliothèques partagées ne sont pas retirées.

## Vérifications

Le harness `WazeValidation` applique le moteur de production aux quatre combinaisons EV/micro. `check_5255.py` compare tous les octets aux tables indépendantes figées : `5255-patchmap.json` pour les modifications précédentes et `native-location-patchmap.json` pour ces trois modifications. Tout autre changement du manifeste, des chaînes, du code ou des autres entrées est refusé.

`native_location_check.py` exécute les vraies instructions ajoutées et les corps Android `z.d` / `z.e`, avec seulement les appels système simulés. Il vérifie les huit combinaisons permission fine accordée/refusée, GPS activé/désactivé et service présent/absent. Il vérifie aussi les signatures des appels et les registres, le vrai `Context`, le type du résultat, l’action des réglages Android, les callbacks de permission et la plage d’exceptions. Quatre mutations négatives doivent échouer : permission ignorée, test GPS remplacé par un second test de permission, ancienne plage d’exceptions et ancienne requête Google.

Le test existant des sept tables des profils précédents et du rejet des originaux modifiés reste actif, y compris avec le mode forcé.

Commandes de vérification statique, après génération des quatre APK par le harness :

```bash
python3 tests/waze/check_5255.py app/build/waze-native-location/base.stock.apk app/build/waze-native-location
python3 tests/waze/check_ev_5255.py app/build/waze-native-location/base.stock.apk app/build/waze-native-location/base.patched.3.apk
```

Pour ART, utiliser `tests/waze/verify_art.py` sur l’APK final signé et un Android accessible. Il faut vérifier les diagnostics de rejet du vérificateur, pas seulement le code de sortie de `dex2oat`.

Ces vérifications ne remplacent pas un test BYD : réception d’une position réelle, GPS éteint/réactivé, refus puis octroi de permission, reprise après fermeture et navigation restent à confirmer sur le véhicule. L’émulateur partagé a déjà présenté les mêmes erreurs graphiques EGL avec l’original et le patch précédent ; ce correctif GPS ne constitue pas une résolution démontrée de cet écran noir.
