# Machine virtuelle Windows pour Waze

La VM de test est dans `D:\BYD-Waze-Windows-vm`. Double-cliquer sur **Demarrer-Waze.cmd** dans ce dossier ouvre la VM puis Waze. Si cette VM est deja lancee, le lanceur la reutilise. Il ne ferme aucune autre VM et refuse un autre appareil sur le meme port.

Les fichiers du lanceur sont aussi conserves dans `tools/windows-waze-vm/`. Ils dependent du SDK et de la VM deja prepares sur D:, sans telechargement automatique. Les journaux de chaque lancement sont dans un nouveau sous-dossier de `D:\BYD-Waze-Windows-vm\logs`.

Cette configuration utilise l'emulateur Windows officiel Google 37.2.12, Android 15 / API 35 Google APIs x86_64 revision 9, l'acceleration WHPX, le GPU hote avec OpenGL ES 3 et la traduction ARM64 nativebridge 0.2.3. L'ancienne VM Android 10 ARM64 sous QEMU/TCG ne permettait pas un lancement graphique fiable de Waze. Les sources, sommes de controle et essais sont consignes dans `app/build/waze-vm-repair/`.

Google Play Services (`com.google.android.gms`) a ete desinstalle uniquement pour l'utilisateur Android 0 **en conservant ses donnees**. Les repertoires de donnees doivent rester presents pour les montages autorises par le zygote Android 15. L'image reste une image Google APIs : ses APK systeme et certains autres composants Google sont presents. Le lanceur verifie l'absence du paquet exact pour utilisateur 0 ; il n'installe ni ne desinstalle rien.

ADB utilise son serveur prive sur le port 5041 et l'appareil `emulator-5558`, AVD `byd_waze_windows35`. Les variables de preferences et de fichiers temporaires sont definies seulement pour les processus du lanceur et pointent sur D:. Pour verifier la disponibilite sans ouvrir Waze :

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File D:\BYD-Waze-Windows-vm\Start-WazeVm.ps1 -NoStartApp
```

Le lanceur attend le demarrage pendant quatre minutes maximum, puis verifie API 35, le pont ARM64, OpenGL ES 3 et Waze installe. Il ne valide pas les conditions d'utilisation a votre place. Le fonctionnement dans cette VM ne valide pas le GPS, les capteurs, la synthese vocale ou la navigation en conduite sur une BYD.


Le 19 octobre 2026, le lanceur a ete teste sous Windows PowerShell 5.1 avec
un demarrage a froid, puis une reutilisation sans nouveau demarrage : meme
identifiant de boot et meme processus Waze. Le bundle patche avec GPS natif,
mode BYD sans GMS, EV et microphone masque affiche son accueil sans erreur
Java, instruction ARM inconnue ou erreur EGL dans le processus Waze.
Google Messages est desactive uniquement dans cette VM dediee : cette application
inutilisee provoquait des fenetres de crash repetitives apres retrait des GMS.

La carte et le guidage restent non valides. Apres « Get started », les journaux
du patche et du temoin original re-signe indiquent `register_error { reason: 1 }`.
Un refus Firebase `API_KEY_ANDROID_APP_BLOCKED` (403) est aussi observe ; le lien
causal exact entre les deux n'est pas etabli. La reparation de la VM ne modifie
ni les attestations ni les contrats serveur. Rapport :
`app/build/waze-vm-repair/final-report.json` ; capture finale :
`app/build/waze-vm-repair/final-waze-screen.png`.
