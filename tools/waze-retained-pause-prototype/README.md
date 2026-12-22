# Sources conservées du prototype Waze

Copie des sources testées le 24 octobre 2026, conservée hors de `app/build`
pour résister à un nettoyage Gradle. Aucun certificat privé, mot de passe,
journal de voiture ou APK n'est inclus dans ce dossier.

État et validation :
[WAZE_RETAINED_PAUSE_PROTOTYPE.md](../../docs/WAZE_RETAINED_PAUSE_PROTOTYPE.md).
`source-snapshot.json` contient le SHA-256 de chacun des fichiers copiés.

Les scripts utilisent le layout d'expérimentation initial. Pour les rejouer,
restaurer ces sous-dossiers dans `app/build/waze-idle/retained-pause/`.
Ils ne constituent pas encore une option du patcher Windows ou Android.
Le support `support/pack_quiet.py` doit être remis dans
`app/build/waze-idle/quiet-background/prototype/pack_quiet.py`, importé par
le packager. Les deux helpers de signature Java sont conservés en source
dans `support/` ; leurs dépendances apksig et les clés restent externes.

Entrées nécessaires, non incluses :

- APK de base du prototype précédent, SHA-256
  `ea298138180cff30f8c50f9fb031c66b6ce44f7ee9a46d5b98f2cfaa160ffadf`.
- `libwaze.so` ARM64 du bundle Waze original, SHA-256
  `f8aaf31e583712658d65ca70b7c03d01225bc03008a0c1de4cc87405f12c4696`,
  attendu par le générateur dans `app/build/waze-camera-points/libwaze.so`.
- SDK Android, NDK 26.1.10909125, JDK et jars dexlib2/baksmali utilisés par
  les scripts. Les chemins d'environnement restent ceux de ce workspace.

Après restauration, `java/build.sh` compile le helper et ses tests. La réécriture
prend l'APK de base, un nouveau dossier de sortie et `java/method-pins-v2.properties`
(21 méthodes). `native/test.py` vérifie les gardes et le contrôleur natif ;
`native/build.py` construit la bibliothèque ARM64. `package/pack_pause.py`
assemble un APK non signé en gardant le manifeste et les autres contenus.

La signature et toute installation sont des opérations séparées. Réutiliser
le certificat de la voiture pour conserver données et splits. La clé de VM
est distincte ; ne jamais l'utiliser pour une mise à jour sur la voiture.

Pour reconstruire l'APK autonome complet à partir du paquet de 28 modules :

```sh
python3 tools/waze-retained-pause-prototype/package_standalone.py
```

Ce script utilise le dossier `Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4-complete/`,
APKEditor 1.4.9 mis en cache dans `~/.cache/byd-waze-build/`, les outils Android
et les clés existantes. Le JAR est épinglé au SHA-256
`a9cd40df818845456be6d696de6110c89edf4b0a0580cb83438ed6b25a366e67` ;
sa source est la release officielle `REAndroid/APKEditor` 1.4.9 sur GitHub.
Les options `--complete`, `--apkeditor`, `--signing-dir` et `--output` permettent
de préciser les chemins. Par défaut, la sortie reste dans
`app/build/waze-idle/standalone-rebuilt/` : le script ne remplace aucun APK public
et n'installe rien. Il vérifie les signatures et modules d'entrée, les DEX,
assets, services et bibliothèques inchangés, les configurations de ressources,
le manifeste, l'alignement et la signature finale. Un rapport JSON accompagne
l'APK ; les métadonnées de fusion peuvent faire varier son SHA entre constructions.

`package_complete.py` produit le paquet alternatif de splits et refuse
d'écraser un dossier existant. Le `base.apk` canonique de ce paquet conserve
le SHA `660fa1…aab0` ; il ne doit jamais être installé seul sur une autre voiture.

Les sondes VM injectent des états de navigation uniquement dans l'émulateur.
Le mode `observe` de la sonde voiture n'injecte aucun état. Une instrumentation
peut arrêter Waze à sa fin ; elle ne doit pas servir de preuve de conservation
du processus après un véritable cycle véhicule.
