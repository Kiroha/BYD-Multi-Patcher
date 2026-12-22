BYD Multi Patcher — Windows x64

1. Extraire entièrement le ZIP dans un dossier (le chemin peut contenir des espaces).
2. Ouvrir « BYD Multi Patcher.exe ».
3. Choisir ABRP 7.1.7 / 7.1.8 / 7.1.12 / 8.0.4, Spotify 9.1, Spotify 8.9 ou Waze 5.25.5.0 / 5.24.0.1, puis le bundle APKM original (base et splits).
4. Choisir un dossier de sortie et les options du patch.
   Le programme crée un nouveau sous-dossier pour chaque résultat.
5. Cliquer sur « Créer les APK patchés » et attendre la fin du journal.

Placez le bundle source dans un dossier accessible en écriture, par exemple
Téléchargements : la validation y crée puis supprime un fichier temporaire.
Un APK isolé ne suffit pas ; le fichier source doit contenir la base et les splits.
Les conteneurs .apkm, .apks et .zip sont proposés dans le sélecteur.

Java est inclus. Aucun Android SDK, Java ou .NET à installer sur le PC.
Un PC Windows 64 bits est requis. L'interface est en français.

Pour ABRP : activer la voix native BYD, choisir Français (France), puis créer
le patch. La voiture doit disposer de la voix française Cerence. Le choix
Cerence ne traduit pas les instructions : régler aussi ABRP en français.

Waze 5.25.5.0 : le patch utilise automatiquement la localisation native Android
pour le GPS et ses contrôles, sans Google Play Services. Garder le GPS Android
et les autorisations de localisation activés.
Pour les autres intégrations ciblées, cocher « Compatibilité BYD sans Google Play
Services », après vérification du bundle 5.25.5.0. Cette option est désactivée
par défaut. Elle désactive les notifications FCM, l’identifiant publicitaire Google,
la connexion Google et la sauvegarde Google des identifiants. Les services
partagés Firebase, l’attestation serveur et les serveurs Waze restent présents.
Recréer le patch depuis le bundle original pour appliquer ce choix.

Les paramètres d'architecture et densité concernent LA VOITURE, pas le PC.
Par défaut : arm64-v8a et 320 dpi. Adapter ces valeurs au véhicule si besoin.

Le dossier contient les APK signés et une archive du bundle. Pour une application
avec plusieurs APK (base et splits), tous les APK requis doivent être installés
ensemble via un installateur de bundles. Le PC ne lance aucune installation
et ne nécessite pas ADB. Ne pas installer seulement base.apk.

Les APK sont signés par une clé locale propre à cette édition PC, conservée dans
%LOCALAPPDATA%\BYD Multi Patcher (dans le dossier utilisateur). Elle est différente de la clé de l'application Android.
La première installation peut nécessiter la désinstallation d'une ancienne
version portant une autre signature : sauvegarder les données au préalable.
Conserver et sauvegarder la clé locale pour les futures mises à jour.

Le lanceur « bin\Diagnostic-Windows.cmd » affiche les erreurs de démarrage.
Ne pas déplacer le fichier EXE hors du dossier extrait.

Ce paquet est assemblé sous Linux. Le démarrage et les écrans de configuration
ont été contrôlés avec le moteur Java Windows natif. Les huit combinaisons
d'options ABRP ont été vérifiées sur le bundle original 7.1.8 fourni. Le rendu
audio et le fonctionnement dans la voiture restent à valider sur le véhicule.

ABRP 7.1.12 et 8.0.4 : deux options indépendantes, désactivées par défaut, permettent de
désactiver les intégrations Google Play Services (push Firebase, connexion Google
native, achats Google Play et scanner Google) et Firebase Analytics. Elles sont
activables après vérification du bundle 7.1.12 ou 8.0.4 ; les anciens profils ne les prennent
pas en charge. Le compte ABRP ordinaire, la navigation et les fonctions BYD sont
conservés. Les SDK restent embarqués et toutes les connexions Google ne sont pas
bloquées. Repatcher puis réinstaller ABRP pour changer ces choix.

ABRP 7.1.12 : « Carte ABRP allégée (sans bâtiments 3D) » retire uniquement
les bâtiments décoratifs des styles ABRP standard jour et nuit. La perspective,
les routes, les noms, les bornes, le GPS et les données batterie sont conservés.
Cette option, désactivée par défaut, nécessite le bundle 7.1.12 vérifié ;
elle n'existe pas pour ABRP 8.0.4, qui propose sa propre option de carte basse définition.
Elle ne couvre pas les cartes satellite ni les styles Mapbox distants.
Repatcher et réinstaller pour l'appliquer. Le gain de fluidité reste à mesurer
sur la voiture ; la cadence du guidage n'est pas modifiée.

ABRP 8.0.4 (6166) : télécharger sur APKMirror le bundle arm64-v8a, 480-640dpi,
Android 10+ (minimum Android 10). Les modifications 8.0.4 sont vérifiées sur
l'APK mais pas encore sur la voiture ; en voix native BYD, targetSdk reste 28
alors que minSdk vaut 29 (installation à confirmer sur la voiture).
