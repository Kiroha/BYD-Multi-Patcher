# Carte ABRP allégée — 7.1.12 / 6050

L'option **Carte ABRP allégée (sans bâtiments 3D)** retire l'affichage des bâtiments en volume des styles ABRP standard, de jour et de nuit. Elle est désactivée par défaut et réservée à l'original 7.1.12 / 6050 reconnu par le patcher.

Utiliser la carte ABRP standard pour comparer le résultat sur le même trajet. Les cartes satellite et les styles Mapbox distants ne sont pas modifiés. Le choix de la perspective, l'orientation suivant la route et le zoom restent disponibles. Le mode ne force pas une carte orientée au nord.

Le but est de réduire le travail de rendu des bâtiments, surtout en ville aux niveaux de zoom où ils sont visibles. Le gain de fluidité et de charge CPU/GPU reste à mesurer sur la tablette BYD. La version d'origine demande déjà 30 images/s en guidage ; cette option ne change pas ce plafond. Elle ne ralentit ni le GPS, ni les données batterie, ni les instructions de navigation.

## Preuves et modification

L'APKM fourni est `com.iternio.abrpapp_7.1.12-6050_2arch_7dpi_24lang_2077b9dc5d63a0ac83ebe3d9c104fcd2_apkmirror.com.apkm`.

- Base original : SHA-256 `bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf`.
- Bundle Hermes original : SHA-256 `7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8`.
- Inspection REA originale réutilisée : `ev_dd625192e8d77ad69fd179518489acff0a4e2f78b81afa84dc529dfb1ffd1b39` ; détails statiques complémentaires dans `app/build/abrp-performance/`.

Le module Hermes #2611 exporte les styles MapTiler/ABRP embarqués et `selectMapboxStyleUrl`. Son combinateur #22971 charge les styles locaux jour/nuit pour le fournisseur MapTiler par défaut ; `BaseMapViewMapbox` #38742 les transmet à RNMapbox avec `styleJSON`. Le chemin Mapbox distant et le satellite restent séparés.

Les modules #2624 (jour, 157 couches) et #2625 (nuit, 156 couches) construisent chacun une couche décorative `building-3d`, de type `fill-extrusion`, à partir du niveau de zoom 14. Deux instructions seulement changent dans `AbrpPerformanceHermesPatch` :

| Fonction | Offset bundle | Instruction | Effet |
| --- | --- | --- | --- |
| #2624 + `0x3509` | `0x8640d8` | `NewObjectWithBufferLong r13, shape1225, valueBuffer355412` | `building-3d.layout.visibility = "none"` |
| #2625 + `0x3006` | `0x869a64` | `NewObjectWithBufferLong r4, shape1225, valueBuffer355412` | même effet de nuit |

Le buffer 355412 existe déjà et contient `{visibility:"none"}`. Le patch change la référence au buffer dans ces deux instructions, sans modifier les chaînes, les formes d'objets ni le pool de valeurs partagés. Les autres couches qui utilisent `{visibility:"visible"}` restent visibles. La couche garde son identifiant et sa place pour préserver les références de placement.

Les sources, les routes, les étiquettes, les POI, les bâtiments plats, le relief et l'ombrage restent identiques. Il ne s'agit pas d'un retrait global de la 3D, d'un changement de moteur ou d'un correctif prouvé à toutes les causes de saccades.

## Validation

L'overlay s'applique après le patch Hermes existant puis les options Google. Sa vérification restaure exactement les deux instructions, répare le footer SHA-1, puis appelle le vérificateur Google/legacy qui authentifie tout le bundle normalisé par ses empreintes existantes. Un footer recalculé ne suffit donc pas à accepter une modification étrangère. Les anciens overloads du moteur passent `lightMap=false`. La demande d'activation sur un profil non pris en charge est rejetée avant de créer le dossier de sortie.

`tests/abrp/PerformanceHermesTest.java` vérifie les 32 compositions Hermes (jour/nuit automatique, TTS, Google Play, Analytics, carte allégée), l'identité du chemin désactivé, les bornes exactes, la normalisation complète et les rejets de corruption, option erronée, patch partiel et repatch. Une régression facultative couvre l'ancien profil 7.1.8 avec l'option désactivée.

`tests/abrp/check_light_map.py` utilise le décodeur Hermes local pour exécuter toutes les instructions des deux constructeurs de styles. Il compare les styles complets, les 313 couches cumulées, les sources et la caméra. La comparaison n'accepte que les deux valeurs de visibilité modifiées. Le test négatif masque aussi une couche voisine afin de vérifier que cette altération est détectée. Il vérifie également que les pools de valeurs, de chaînes et de formes sont inchangés.

Exemple, après compilation du nouveau patcher et des tests :

```bash
java -Xmx512m -cp 'TEST_CLASSES:desktop/build/install/byd-multi-patcher/lib/*' \
  com.bydspotifymanager.app.PerformanceHermesTest \
  app/build/abrp-google/base.apk app/build/abrp-map-light/all-options.bundle \
  app/build/abrp718/index.android.bundle
python3 tests/abrp/check_light_map.py app/build/abrp-google/base.apk \
  app/build/abrp-map-light/all-options.bundle \
  --before-light app/build/abrp-map-light/all-options.bundle.prior.bundle
```

Le test Java écrit aussi le bundle précédent dans `OUTPUT.prior.bundle`. `--before-light` permet de comparer les pools au bon état antérieur : les options TTS et jour/nuit modifient légitimement le pool des réglages. Sans cet argument, le comparateur de pools utilise l'original, adapté à un overlay carte seul. Les styles complets sont toujours comparés à l'original.

Le décodeur est recherché dans `app/build/hermes-dec/src`, ou fourni par `--decoder-dir`. Il s'agit d'un outil d'analyse local ; les APK/bundles propriétaires et ce décodeur ne sont pas incorporés à la distribution du patcher. Cette validation de configuration n'est pas une mesure de fréquence d'images sur la voiture.
