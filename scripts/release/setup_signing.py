#!/usr/bin/env python3
"""Sets up the signing key of the GitHub releases, once, on the owner's PC.

1. Copies the debug key, with which the installed app is signed, into a new key
   file protected by a password that the owner chooses. The key itself does not
   change, so the releases install over the app and keep the library.
2. Stores the file and its password in a KeePassXC database, and reads them back.
3. Sends the four ANDROID_* secrets to GitHub.

The passwords are asked in windows. They are never printed, written to a file or
put on a command line. When the KeePassXC entry already exists, the key is read
from it and only step 3 is done, so the script can simply be run again.
"""

from __future__ import annotations

import base64
import os
import re
import shutil
import subprocess
import sys
import tempfile
import tkinter
from pathlib import Path
from tkinter import filedialog, messagebox, simpledialog

REPO = "Lypris/Episteme-2.0"
ENTRY = "Episteme 2.0 - cle de signature Android"
ATTACHMENT = "episteme-release.p12"
ALIAS = "episteme"
MIN_LENGTH = 16
DEBUG_KEYSTORE = Path.home() / ".android" / "debug.keystore"
# The standard, public values of every Android debug key.
DEBUG_ALIAS, DEBUG_PASSWORD = "androiddebugkey", "android"


class Stop(Exception):
    """A reason to stop, written for the owner."""


def find_program(name: str, *folders: str | None) -> str:
    for folder in folders:
        if folder and (path := Path(folder, name + ".exe")).is_file():
            return str(path)
    if path := shutil.which(name):
        return path
    raise Stop(f"Programme introuvable : {name}")


def run(command: list[str], *, lines: list[str] | None = None, secrets: dict[str, str] | None = None):
    """Runs a program. `lines` go to its standard input, `secrets` to its environment."""
    return subprocess.run(
        command,
        input="".join(line + "\n" for line in lines or []).encode("utf-8"),
        env={**os.environ, **(secrets or {})},
        capture_output=True,
    )


def text(output: bytes) -> str:
    return output.decode("utf-8", errors="replace").strip()


# ------------------------------------------------------------------ key file


def certificate(keytool: str, file: Path, alias: str, password: str) -> str:
    """SHA-256 of the certificate; fails when the password or the alias is wrong."""
    result = run(
        [keytool, "-J-Duser.language=en", "-list", "-v", "-keystore", str(file), "-alias", alias,
         "-storepass:env", "SIGNING_STORE"],
        secrets={"SIGNING_STORE": password},
    )
    found = re.search(r"SHA-?256: ([0-9A-F:]{95})", text(result.stdout))
    if result.returncode or not found:
        raise Stop(f"La clé de {file} ne s'ouvre pas avec ce mot de passe.")
    return found[1]


def copy_key(keytool: str, target: Path, password: str) -> None:
    result = run(
        [keytool, "-importkeystore", "-noprompt",
         "-srckeystore", str(DEBUG_KEYSTORE), "-srcalias", DEBUG_ALIAS,
         "-srcstorepass:env", "SIGNING_OLD", "-srckeypass:env", "SIGNING_OLD",
         "-destkeystore", str(target), "-deststoretype", "PKCS12", "-destalias", ALIAS,
         "-deststorepass:env", "SIGNING_NEW", "-destkeypass:env", "SIGNING_NEW"],
        secrets={"SIGNING_OLD": DEBUG_PASSWORD, "SIGNING_NEW": password},
    )
    if result.returncode or not target.is_file():
        raise Stop("La copie de la clé a échoué :\n" + text(result.stdout + result.stderr))


# ------------------------------------------------------------------ KeePassXC


class Vault:
    def __init__(self, cli: str, database: str, password: str) -> None:
        self.cli, self.database, self.password = cli, database, password

    def command(self, name: str, *args: str, options: tuple[str, ...] = (), more: tuple[str, ...] = ()):
        return run([self.cli, name, "-q", *options, self.database, *args], lines=[self.password, *more])

    def opens(self) -> bool:
        return self.command("ls").returncode == 0

    def has_entry(self) -> bool:
        return ENTRY in text(self.command("ls").stdout).splitlines()

    def add(self, password: str, file: Path, fingerprint: str) -> None:
        notes = (
            f"Cle qui signe les APK de https://github.com/{REPO}. Sans elle, plus aucune mise a jour possible. "
            f"Fichier joint : {ATTACHMENT}. Alias : {ALIAS}. Certificat SHA-256 : {fingerprint}"
        )
        options = ("-u", ALIAS, "--url", f"https://github.com/{REPO}", "--notes", notes, "-p")
        result = self.command("add", ENTRY, options=options, more=(password,))
        if result.returncode:
            raise Stop("KeePassXC n'a pas créé l'entrée :\n" + text(result.stderr))
        result = self.command("attachment-import", ENTRY, ATTACHMENT, str(file))
        if result.returncode:
            raise Stop("KeePassXC n'a pas enregistré le fichier de la clé :\n" + text(result.stderr))

    def read(self, folder: Path) -> tuple[str, Path]:
        """The password and the key file, as they are in the database."""
        shown = self.command("show", ENTRY, options=("-s", "-a", "Password"))
        file = folder / "from-keepassxc.p12"
        exported = self.command("attachment-export", ENTRY, ATTACHMENT, str(file))
        if shown.returncode or exported.returncode or not file.is_file():
            raise Stop(
                f"L'entrée « {ENTRY} » de KeePassXC est incomplète. "
                "Supprimez-la dans KeePassXC, puis relancez ce script."
            )
        return shown.stdout.decode("utf-8").rstrip("\r\n"), file


# ------------------------------------------------------------------ GitHub


def send_secrets(gh: str, file: Path, password: str) -> None:
    values = {
        "ANDROID_KEYSTORE_BASE64": base64.b64encode(file.read_bytes()).decode("ascii"),
        "ANDROID_KEYSTORE_PASSWORD": password,
        "ANDROID_KEY_ALIAS": ALIAS,
        "ANDROID_KEY_PASSWORD": password,
    }
    for name, value in values.items():
        result = run([gh, "secret", "set", name, "-R", REPO], lines=[value])
        if result.returncode:
            raise Stop(f"GitHub a refusé le secret {name} :\n{text(result.stderr)}")
        print(f"  secret envoyé : {name}")
    listed = text(run([gh, "secret", "list", "-R", REPO]).stdout)
    if missing := [name for name in values if name not in listed]:
        raise Stop("Secrets absents de GitHub : " + ", ".join(missing))


# ------------------------------------------------------------------ windows


def ask_password(title: str, prompt: str) -> str:
    value = simpledialog.askstring(title, prompt, show="•")
    if value is None:
        raise Stop("Annulé, rien d'autre n'a été changé.")
    return value


def open_vault(cli: str) -> Vault:
    database = filedialog.askopenfilename(
        title="Choisissez votre base KeePassXC", filetypes=[("Base KeePassXC", "*.kdbx")]
    )
    if not database:
        raise Stop("Aucune base choisie. Créez-en une dans KeePassXC (Base de données > Nouvelle), puis relancez.")
    while True:
        vault = Vault(cli, database, ask_password(
            "KeePassXC", f"Mot de passe maître de la base {Path(database).name} :"
        ))
        if vault.opens():
            return vault
        messagebox.showerror("KeePassXC", "La base ne s'ouvre pas avec ce mot de passe. Réessayez.")


def choose_password() -> str:
    while True:
        password = ask_password(
            "Clé de signature",
            "Collez le mot de passe fort généré pour la clé de signature\n"
            f"({MIN_LENGTH} caractères ou plus, lettres sans accent, chiffres et symboles) :",
        )
        if len(password) < MIN_LENGTH or not all("!" <= c <= "~" for c in password):
            messagebox.showerror("Clé de signature", f"Il faut au moins {MIN_LENGTH} caractères, sans espace ni accent.")
        elif ask_password("Clé de signature", "Collez-le une seconde fois :") != password:
            messagebox.showerror("Clé de signature", "Les deux saisies sont différentes. Recommencez.")
        else:
            return password


def main() -> None:
    java = os.environ.get("JAVA_HOME")
    keytool = find_program("keytool", java and str(Path(java, "bin")), r"C:\Program Files\Java\jdk-21\bin")
    cli = find_program("keepassxc-cli", r"C:\Program Files\KeePassXC")
    gh = find_program("gh")
    if run([gh, "auth", "status"]).returncode:
        raise Stop("GitHub CLI n'est pas connecté : lancez d'abord « gh auth login ».")
    if not DEBUG_KEYSTORE.is_file():
        raise Stop(f"Clé introuvable : {DEBUG_KEYSTORE}")
    expected = certificate(keytool, DEBUG_KEYSTORE, DEBUG_ALIAS, DEBUG_PASSWORD)

    vault = open_vault(cli)
    with tempfile.TemporaryDirectory(prefix="episteme-") as name:
        folder = Path(name)
        if vault.has_entry():
            print(f"L'entrée « {ENTRY} » existe déjà : la clé en est relue.")
        else:
            password = choose_password()
            copy = folder / ATTACHMENT
            copy_key(keytool, copy, password)
            vault.add(password, copy, expected)
            print(f"Clé enregistrée dans KeePassXC : « {ENTRY} »")

        # What is sent is what KeePassXC gives back: the backup is proven to work.
        password, file = vault.read(folder)
        if certificate(keytool, file, ALIAS, password) != expected:
            raise Stop("La clé de KeePassXC n'est pas celle de l'application installée. Rien n'a été envoyé.")
        print("Clé relue et vérifiée : c'est bien celle de l'application installée.")
        send_secrets(gh, file, password)

    print(f"\nTerminé. Certificat SHA-256 : {expected}")
    messagebox.showinfo("Terminé", "La clé est dans KeePassXC et les 4 secrets sont sur GitHub.")


if __name__ == "__main__":
    window = tkinter.Tk()
    window.withdraw()
    window.attributes("-topmost", True)  # the dialogs would open behind the terminal
    try:
        main()
    except Stop as reason:
        messagebox.showerror("Arrêt", str(reason))
        sys.exit(f"Arrêt : {reason}")
