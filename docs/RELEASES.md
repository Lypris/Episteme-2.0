# Publier une version signée

Le workflow **Release** (`.github/workflows/release.yml`) construit l'APK sur GitHub, le signe avec votre clé et le publie dans les [releases du dépôt](https://github.com/Lypris/Episteme-2.0/releases). Il vérifie aussi chaque pull request vers `custom` : tests unitaires et build de release, signé avec une clé jetable, sans accès à vos secrets.

## 1. À faire une seule fois

Toutes les commandes sont pour PowerShell, sur votre PC.

### Vérifier GitHub Actions

Ouvrez l'onglet [Actions](https://github.com/Lypris/Episteme-2.0/actions). Si GitHub affiche un bouton pour activer les workflows (cas fréquent des forks), cliquez dessus. Il n'y a rien à changer dans *Settings > Actions > Workflow permissions* : le réglage « Read » suffit, car seule la tâche qui publie demande le droit d'écriture.

### Mettre en place la clé de signature

Android n'accepte une mise à jour que si elle est signée avec **la même clé** que l'application installée. Le script garde donc la clé actuelle, celle de debug de votre PC, mais en fait une copie protégée par un vrai mot de passe :

```powershell
python scripts/release/setup_signing.py
```

Avant de le lancer, créez dans KeePassXC une base (*Base de données > Nouvelle*) et un mot de passe fort (*Outils > Générateur de mot de passe*, 16 caractères ou plus, sans accent). Le script ouvre des fenêtres et demande :

1. le fichier `.kdbx` et son mot de passe maître ;
2. le mot de passe fort de la clé, deux fois.

Il range la clé et son mot de passe dans l'entrée « Episteme 2.0 - cle de signature Android », les relit pour vérifier la sauvegarde, puis envoie les 4 secrets à GitHub. Aucun mot de passe n'est affiché ni écrit ailleurs. Si l'envoi échoue, relancez le script : il reprend la clé dans KeePassXC.

À savoir :

- **Copiez le fichier `.kdbx` sur un autre support.** Sans la clé, plus aucune mise à jour n'est possible, et GitHub ne permet pas de relire un secret.
- L'original, `%USERPROFILE%\.android\debug.keystore`, reste sur le PC pour les builds de debug, avec le mot de passe public `android` : **ce fichier seul suffit pour signer à votre place**, ne le donnez à personne.
- Toute personne qui a le droit d'écrire dans le dépôt peut se servir de la clé par un workflow.
- Pour changer de clé un jour sans désinstaller, `apksigner rotate` crée une « lignée » (Android 13 et plus par défaut). Il faudrait adapter le workflow et garder les deux clés.

### Facultatif : couper « CLA Assistant »

Ce workflow hérité d'Episteme échoue à chaque pull request et ne sert pas ici :

```powershell
gh workflow disable "CLA Assistant" -R Lypris/Episteme-2.0
```

## 2. Pour chaque version

### Le numéro

`1.0.62+001.2` se lit : Episteme **1.0.62**, avec la version **+001** du fork de ShiroiKuma0, et notre **2**<sup>e</sup> version par-dessus. Le dernier chiffre repart à 1 quand la base change.

| Situation | Commande | Résultat |
|---|---|---|
| Nos propres changements | `python scripts/release/bump_version.py` | `1.0.62+001.1` → `1.0.62+001.2` |
| La version +013 du fork vient d'être fusionnée | `python scripts/release/bump_version.py --fork 13` | `1.0.62+001.2` → `1.0.62+013.1` |

Le numéro d'Episteme arrive avec la fusion du fork. Lors de cette fusion, `gradle.properties` est en conflit : gardez le plus grand `FORK_VERSION_CODE` des deux, car Android refuse d'installer un code plus petit.

### Les étapes

1. **Monter la version**, dans la branche de travail :
   ```powershell
   python scripts/release/bump_version.py
   ```
   avec `--fork <N>` après une fusion du fork. Le script affiche la nouvelle version.
2. **Écrire le changelog** : une section `## 1.0.62+001.2 — AAAA-MM-JJ` en haut de `CHANGELOG-shiroikuma.md`, avec le numéro affiché à l'étape 1. Elle devient le texte de la release.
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
| `the signing key cannot be used` | Mot de passe, alias ou fichier incorrect : relancer `python scripts/release/setup_signing.py`. |
| `The release … already exists` | Cette version est publiée : reprendre à l'étape 1 de la partie 2. |
| `The tag … already exists` | Publier le brouillon en attente, ou l'abandonner avec `gh release delete "episteme2-<version>" --cleanup-tag -R Lypris/Episteme-2.0`, puis relancer. |
| `The tag … does not match the version` | Supprimer le tag poussé à la main et utiliser *Run workflow*. |
| `has no section "## …"` | Compléter `CHANGELOG-shiroikuma.md`, fusionner, relancer. |
| `Run this workflow on the branch custom` | Choisir `custom` dans *Run workflow*. |
| `this APK must not be published` | L'APK ne correspond pas à la version attendue ; la liste sous le message dit pourquoi. Rien n'a été publié. |
| Erreur de réseau ou de téléchargement | *Re-run failed jobs*. |

Pour lire un plantage d'une release, le fichier `r8-mapping` de l'exécution (gardé 90 jours) redonne les vrais noms des classes.
