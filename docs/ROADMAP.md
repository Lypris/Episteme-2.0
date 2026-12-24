# Roadmap

## [x] Mise à jour README
- Retirer les éléments en japonais du README.
- Ajouter les ajouts / différences avec le fork et l'app d'origine.
- Mettre le logo de l'app à jour avec sa version violette utilisée.
- Ajouter quelques screenshots de l'app pris sur la tablette Xiaomi.

## [x] Refonte vue BD dans la recherche
- Affichage plus moderne de la vue BD dans la recherche.
- Fait : grille de couvertures, badges « dans votre bibliothèque » et « +N éditions ».

## [x] Amélioration de la fiabilité de la détection des exemplaires déjà présents dans la bibliothèque
- **Problème 1** : Dans l'onglet recherche, un tome qui est présent dans la bibliothèque, dans l'onglet "dans votre bibliothèque", peut ne pas être indiqué comme présent dans la bibliothèque quand on est dans l'onglet "BDthèque" (ex: Murena INT).
  - Fait : les intégrales sont reconnues (`INT`, `INT1`…), ainsi que les réimpressions (`3R2024`) et les articles en fin de nom (« Nombrils (Les) »).
- **Problème 2** : Si on recherche "Blake et Mortimer", les résultats "BDthèque" indiquent 100 (le maximum), mais ils présentent des résultats pour des éditions anglaises, espagnoles, etc. Il faudrait mettre en avant les éditions qui sont dans la langue de l'application (selon l'utilisateur) et afficher en priorité les éditions de la langue utilisateur si elles existent, ou alors en français si la source utilisée est BDthèque.
  - Fait : langue de l'app, puis français, puis « Autres langues ». Les 470 lignes de la page sont classées avant d'être coupées à 300.
- **Problème 3** : Améliorer la distinction des albums selon leurs éditions. Par exemple, si on recherche "Buck Danny", on obtient une centaine de résultats de la part de BDthèque, alors qu'il y a plusieurs fois le même tome d'une édition différente. Il faudrait le présenter une seule fois, avec la couverture d'une des éditions, et, en cliquant dessus, présenter les autres éditions existantes pour ce même album.
  - Fait : un album par série / numéro / titre, couverture de l'édition principale (ou de celle possédée), feuille des éditions au toucher.

## [x] Amélioration de la détection des albums manquants (hors ligne)
- Améliorer la fonctionnalité qui permet de détecter les albums manquants, pour enregistrer ces informations et pouvoir y accéder hors ligne.
- À ce moment-là, indiquer que l'application est hors ligne et donc qu'elle n'a pas réalisé de scan plus récent que la dernière fois qu'elle a été connectée.
- Cela permet de garder cette info ; la plupart du temps l'utilisateur n'aura pas modifié ses fichiers locaux. Il n'y aura donc pas de nouvelles sections qui apparaîtront, ce qui serait étrange quand on est dans un dossier et qu'un album apparaît soudainement en haut.
  - Fait : vérifications stockées dans `files/discovery/series-catalogs.json`, rafraîchies au bout de 7 jours.

## [x] Section "albums manquants" sur la page d'accueil
- Sur la page d'accueil, au-dessus de la section des suggestions, ajouter une section qui reprend les albums qui manquent, c'est-à-dire tout ce qui a été trouvé comme manquant d'après les collections de l'utilisateur.

## [x] Suppression de l'onglet Bibliothèque (ancien)
- Supprimer totalement l'onglet Bibliothèque qui est remplacé par l'onglet actuel "Bibliothèque Beta".
- Renommer ensuite simplement cet onglet en "Bibliothèque".
  - Fait : l'onglet n'est plus affiché (le code amont reste, pour faciliter les rebases).

## [x] Modifier le système de livre commencé
- Modifier le taux minimal à 7% pour les BD/comics/mangas pour éviter tous les livres affichés comme commencés alors que j'ai juste ouvert la page de garde ou autre.
  - Fait : sous 7 %, une archive BD (CBZ / CBR / CB7 / CBT) compte comme non lue (accueil, « Continuer la lecture », filtres) ; elle se rouvre toujours à la page quittée.

## [x] Lecture case par case
- Fait : bouton dans la barre du lecteur BD (`comics/panels`). Détection des cases sur l'appareil, sans réseau ni modèle à télécharger ; zoom animé de case en case, assombrissement réglable, sens manga par album, page entière si les cases ne sont pas sûres.
- Limite connue : des cases séparées par une gouttière oblique sont montrées ensemble. Contrôle à l'œil sur 108 planches de 6 albums : 77 découpées exactement, 24 avec des cases regroupées, 5 mal découpées, 1 avec des cases qui se chevauchent, 1 montrée entière. Aucun manga réel essayé.

## [x] Planches favorites et mosaïque des pages
- Fait : étoile dans le lecteur, galerie sur l'accueil, note, partage, retour à la page (`comics/favorites`).

## [x] Réglage de l'image des scans
- Fait : préréglages (« Scan jauni », « Couleurs vives »…) et curseurs, par album ou pour toutes les BD (`comics/image`). Les fichiers ne sont pas modifiés.

## [x] Journal de lecture et fin d'album
- Fait : temps, série de jours, albums terminés, objectif de la semaine (`comics/journal`) ; à la dernière page, note sur 5 et tome suivant, ou tome manquant (`comics/finish`). Le journal commence avec cette version.

## [x] Releases signées sur GitHub
- Fait : workflow « Release », mode d'emploi dans [RELEASES.md](RELEASES.md).

## [ ] Scrap de données via API et autres sources
- Scrap des données via API et autres sources : **Bright Data**, **BDFuge**, **BDVore**, …

## [x] Support du format JPEG XL dans les archives BD (CBZ / CBR / CB7)
- Aujourd'hui, les pages `.jxl` sont ignorées : une archive ne contenant que du JPEG XL s'ouvre comme un livre vide.
- Le filtre d'extensions est codé en dur dans `ArchiveDocumentWrapper` (`app/.../pdf/UniversalDocument.kt`, lignes 633 et 671), et `BitmapRegionDecoder` / `BitmapFactory` ne savent pas décoder le JXL (minSdk 26).
- Piste : décodeur JNI `awxkee/jxl-coder` (libjxl) enregistré dans Coil, puis ajout de `jxl` aux filtres, au mapping MIME et au générateur de miniatures.
- Tests : fixture `.jxl` pré-encodée ; CBZ 100 % JXL, CBZ mixte JPEG + JXL (ordre des pages), CBR et CB7 avec une page JXL, fichier `.jxl` corrompu (seule la page échoue).
- Estimation : 1 à 1,5 jour (Android uniquement). Vérifier le poids ajouté à l'APK arm64 (environ 1 à 2 Mo).
  - Fait : `jxl-coder` 2.6.1 ; une page est reconnue à sa signature (`whitebear/JxlImages.kt`), décodée entière (libjxl n'a pas de décodage par région) et gardée tant qu'elle est ouverte ; les miniatures la décodent en petit. Pas besoin de Coil : couvertures, badges de résolution et flux OPDS passent par le même chemin.
  - Les `libbrotli*.so` exclues par l'amont sont réintégrées (libjxl en dépend). Poids : environ 5,5 Mo de `.so` arm64 non compressées (brotli compris).
  - Vérifié sur la tablette : CBZ 100 % JXL, CBZ mixte (ordre conservé), CBT, CBR, page corrompue (page blanche, le reste s'affiche). CB7 non testé (aucun outil 7z ici ; même chemin libarchive que CBR / CBT).

## [x] Bouton « Titre suivant » dans le lecteur BD
- Dans la vue de lecture d'une BD, ajouter un bouton pour passer directement à l'album suivant de la collection en cours (ex. : Tome 1 → Tome 2).
- S'appuyer sur le regroupement par série déjà utilisé dans la bibliothèque (`discovery/ShelfSeries.kt`).
  - Fait : visible avec les barres du lecteur et sur la dernière page (`discovery/NextAlbum.kt`) ; saute un tome absent, les intégrales ne suivent que des intégrales ; un album terminé reprend à la page 1.

## [x] UI : refonte de la page d'accueil
- Moderniser la page d'accueil.
- Utiliser des miniatures de couverture à coins arrondis, comme partout ailleurs dans l'app.
  - Fait : raccourcis en haut, grande carte « Reprendre la lecture », couvertures arrondies, légende série + tome pour les BD.

## Note : abandon de la version desktop
- La version desktop ne sera plus maintenue : le travail se concentre uniquement sur la version Android.
- Le code desktop amont reste en place pour ne pas compliquer les rebases ; il n'est simplement plus ni construit ni testé.
