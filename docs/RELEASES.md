# Publier une version signée

Le workflow **Release** (`.github/workflows/release.yml`) construit l'APK sur GitHub, le signe avec votre clé et le publie dans les [releases du dépôt](https://github.com/Lypris/Episteme-2.0/releases). Il vérifie aussi chaque pull request vers `custom` : tests unitaires et build de release, signé avec une clé jetable, sans accès à vos secrets.

## 1. À faire une seule fois

Toutes les commandes sont pour PowerShell, sur votre PC.

### Vérifier GitHub Actions

Ouvrez l'onglet [Actions](https://github.com/Lypris/Episteme-2.0/actions). Si GitHub affiche un bouton pour activer les workflows (cas fréquent des forks), cliquez dessus. Il n'y a rien à changer dans *Settings > Actions > Workflow permissions* : le réglage « Read » suffit, car seule la tâche qui publie demande le droit d'écriture.

### Choisir la clé de signature

Android n'accepte une mise à jour que si elle est signée avec **la même clé** que l'application installée.

| | Votre clé de debug actuelle (recommandé) | Une nouvelle clé dédiée |
|---|---|---|
| Tablette | Les releases s'installent par-dessus l'application, bibliothèque conservée | Il faut désinstaller une fois : exporter la sauvegarde ZIP, désinstaller, installer, restaurer |
| Builds de votre PC (`assembleOssDebug`) | S'installent toujours par-dessus une release | Ne s'installent plus par-dessus une release, sauf à les signer avec la nouvelle clé |
| Sécurité | Clé personnelle, commune à toutes vos applications de debug ; son mot de passe est public (`android`), donc **le fichier seul suffit pour signer à votre place** | Clé réservée à Episteme, avec un vrai mot de passe |

Dans les deux cas, la clé est chiffrée dans les secrets GitHub, mais toute personne qui a le droit d'écrire dans le dépôt peut s'en servir par un workflow. Ne donnez ce droit à personne sans y penser.

Pour plus tard : `apksigner rotate` crée une « lignée » qui prouve que l'ancienne clé autorise la nouvelle, ce qui permet de changer de clé sans désinstaller sur les versions récentes d'Android (13 et plus par défaut). Il faudrait alors adapter le workflow et garder les deux clés.

### Sauvegarder la clé

Sans ce fichier, plus aucune mise à jour n'est possible, et GitHub ne permet pas de relire un secret. Copiez-le sur un support privé (clé USB, gestionnaire de mots de passe), **jamais dans le dépôt** :

```powershell
Copy-Item "$env:USERPROFILE\.android\debug.keystore" "E:\Sauvegarde\episteme-debug.keystore"   # adaptez la destination
```

### Ajouter les 4 secrets

`gh auth status` doit afficher le compte `Lypris`. La clé passe directement du fichier à GitHub, sans s'afficher :

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) | gh secret set ANDROID_KEYSTORE_BASE64 -R Lypris/Episteme-2.0
gh secret set ANDROID_KEYSTORE_PASSWORD -R Lypris/Episteme-2.0 --body "android"
gh secret set ANDROID_KEY_ALIAS -R Lypris/Episteme-2.0 --body "androiddebugkey"
gh secret set ANDROID_KEY_PASSWORD -R Lypris/Episteme-2.0 --body "android"
gh secret list -R Lypris/Episteme-2.0
```

`android` et `androiddebugkey` sont les valeurs standard de toute clé de debug Android. Avec une clé dédiée, adaptez le chemin et l'alias, et omettez `--body` pour les mots de passe : `gh` les demande sans les afficher.

### Facultatif : couper « CLA Assistant »

Ce workflow hérité d'Episteme échoue à chaque pull request et ne sert pas ici :

```powershell
gh workflow disable "CLA Assistant" -R Lypris/Episteme-2.0
```

## 2. Pour chaque version

1. **Monter la version**, dans la branche de travail :
   ```powershell
   python scripts/release/bump_version.py
   ```
   Le script ajoute 1 à `BUILD_NUMBER` et à `FORK_VERSION_CODE` (`gradle.properties`) et affiche la nouvelle version.
2. **Écrire le changelog** : une section `## 1.0.62+003 — AAAA-MM-JJ` en haut de `CHANGELOG-shiroikuma.md`, avec le numéro affiché à l'étape 1. Elle devient le texte de la release.
3. **Fusionner la PR** dans `custom`, une fois ses vérifications au vert.
4. **Lancer** : [Actions > Release](https://github.com/Lypris/Episteme-2.0/actions/workflows/release.yml) > *Run workflow*, branche `custom`. Cochez *draft* pour relire et essayer l'APK avant de publier.

Le workflow crée le tag `episteme2-<version>`, puis la release avec l'APK et son fichier `.sha256`. Pousser vous-même ce tag sur un commit de `custom` donne le même résultat.

**Pour la toute première release**, cochez *draft* et, avant d'installer :

- exportez une sauvegarde ZIP depuis l'application ;
- comparez l'empreinte `certificate=` du résumé de l'exécution avec celle de votre clé. Elles doivent être identiques :
  ```powershell
  & "C:\Program Files\Java\jdk-21\bin\keytool.exe" -list -keystore "$env:USERPROFILE\.android\debug.keystore" -storepass android
  ```

## 3. Installer sur la tablette

- **Navigateur** : ouvrez la page de la release, touchez le fichier `.apk` dans *Assets*, puis ouvrez-le. La première fois, Android demande d'autoriser le navigateur à installer des applications inconnues. Un brouillon n'est visible que si vous êtes connecté à GitHub.
- **Obtainium** : ajoutez l'application avec l'adresse `https://github.com/Lypris/Episteme-2.0`. Il signale ensuite les nouvelles releases (ni les brouillons ni, par défaut, les pré-releases). S'il ne reconnaît pas la version installée, réglez l'extraction de version sur `episteme2-(.+)`, groupe `1`.

Si Android annonce un conflit avec l'application installée, la clé est différente : **ne désinstallez pas**, cela effacerait la bibliothèque. Vérifiez d'abord l'empreinte ci-dessus.

Les releases ne sont pas débogables : ni débogueur, ni `adb shell run-as`. Pour déboguer, installez un build de votre PC par-dessus avec `adb install -r` : même clé, données conservées. Son `FORK_VERSION_CODE` ne doit pas être inférieur à celui de la release installée.

## 4. En cas d'échec

Ouvrez l'exécution en rouge dans l'onglet Actions ; le message figure en haut de la page ou à la fin de l'étape en erreur.

| Message | Que faire |
|---|---|
| `Missing repository secrets: …` | Ajouter les secrets cités (partie 1). |
| `the signing key cannot be used` | Mot de passe, alias ou fichier incorrect : refaire les 4 commandes `gh secret set`. |
| `The release … already exists` | Cette version est publiée : reprendre à l'étape 1 de la partie 2. |
| `The tag … already exists` | Publier le brouillon en attente, ou l'abandonner avec `gh release delete "episteme2-<version>" --cleanup-tag -R Lypris/Episteme-2.0`, puis relancer. |
| `The tag … does not match the version` | Supprimer le tag poussé à la main et utiliser *Run workflow*. |
| `has no section "## …"` | Compléter `CHANGELOG-shiroikuma.md`, fusionner, relancer. |
| `Run this workflow on the branch custom` | Choisir `custom` dans *Run workflow*. |
| `this APK must not be published` | L'APK ne correspond pas à la version attendue ; la liste sous le message dit pourquoi. Rien n'a été publié. |
| Erreur de réseau ou de téléchargement | *Re-run failed jobs*. |

Pour lire un plantage d'une release, le fichier `r8-mapping` de l'exécution (gardé 90 jours) redonne les vrais noms des classes.
