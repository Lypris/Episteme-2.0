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

## [ ] Scrap de données via API et autres sources
- Scrap des données via API et autres sources : **Bright Data**, **BDFuge**, **BDVore**, …
