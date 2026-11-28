#!/usr/bin/env python3
"""Publica o MMRota no GitHub: código, tags e APK via interface Tkinter."""

import json
import os
import re
import shutil
import subprocess
import tkinter as tk
import uuid
from pathlib import Path
from tkinter import messagebox, scrolledtext, ttk
from urllib.error import HTTPError
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parent
REPO = "pistosbo-creator/MMRota"
BRANCH_LOCAL = "master"
BRANCH_REMOTE = "main"
COLLABORATOR_TO_REMOVE = "codebuff-team"
TAG = "v1.0.0"
APK = ROOT / "MMRota-1.0.0.apk"
GIT = shutil.which("git") or "git"


class App:
    def __init__(self, root: tk.Tk):
        self.root = root
        self.root.title("Publicar MMRota no GitHub")
        self.root.geometry("820x620")
        self.running = False

        frame = ttk.Frame(root, padding=12)
        frame.pack(fill=tk.BOTH, expand=True)

        ttk.Label(frame, text=f"Repositório: {REPO}").grid(row=0, column=0, columnspan=3, sticky="w")
        ttk.Label(frame, text=f"Diretório: {ROOT}").grid(row=1, column=0, columnspan=3, sticky="w")

        ttk.Label(frame, text="Usuário:").grid(row=2, column=0, sticky="w", pady=(10, 2))
        self.user = ttk.Entry(frame, width=40)
        self.user.grid(row=2, column=1, sticky="w")
        self.user.insert(0, "pistosbo-creator")

        ttk.Label(frame, text="Token:").grid(row=3, column=0, sticky="w")
        self.token = ttk.Entry(frame, width=48, show="*")
        self.token.grid(row=3, column=1, sticky="w")
        self.show = tk.BooleanVar()
        ttk.Checkbutton(frame, text="Mostrar", variable=self.show, command=self._toggle_token).grid(row=3, column=2)

        actions = ttk.Frame(frame)
        actions.grid(row=4, column=0, columnspan=3, pady=12, sticky="w")
        self.run_btn = ttk.Button(actions, text="Publicar tudo", command=self.start)
        self.run_btn.pack(side=tk.LEFT)
        self.remove_collaborator_btn = ttk.Button(
            actions,
            text=f"Remover {COLLABORATOR_TO_REMOVE}",
            command=self.start_remove_collaborator,
        )
        self.remove_collaborator_btn.pack(side=tk.LEFT, padx=(8, 0))

        self.log = scrolledtext.ScrolledText(frame, height=24, state="disabled", wrap=tk.WORD)
        self.log.grid(row=5, column=0, columnspan=3, sticky="nsew")
        frame.rowconfigure(5, weight=1)
        frame.columnconfigure(1, weight=1)

    def _toggle_token(self):
        self.token.config(show="" if self.show.get() else "*")

    def out(self, text: str):
        self.log.config(state="normal")
        self.log.insert(tk.END, text + "\n")
        self.log.see(tk.END)
        self.log.config(state="disabled")
        self.root.update_idletasks()

    def run_cmd(self, args, check=True):
        self.out("$ " + " ".join(str(a) for a in args))
        result = subprocess.run(
            [str(a) for a in args],
            cwd=ROOT,
            capture_output=True,
            text=True,
            input="",
        )
        if result.stdout.strip():
            self.out(result.stdout.strip())
        if result.stderr.strip():
            self.out(result.stderr.strip())
        if check and result.returncode != 0:
            raise RuntimeError(f"comando falhou ({result.returncode}): {' '.join(str(a) for a in args)}")
        return result

    def git(self, *args, check=True):
        return self.run_cmd([GIT, *args], check=check)

    def approve_credentials(self, user: str, token: str):
        payload = (
            "protocol=https\n"
            "host=github.com\n"
            f"username={user}\n"
            f"password={token}\n"
            "\n"
        )
        self.out("$ git credential approve (token não exibido)")
        result = subprocess.run(
            [GIT, "credential", "approve"],
            cwd=ROOT,
            input=payload,
            text=True,
            capture_output=True,
        )
        if result.returncode != 0:
            raise RuntimeError(f"falha ao aprovar credencial: {result.stderr.strip()}")

    def finish_merge_if_needed(self):
        merge_head = self.git("rev-parse", "-q", "--verify", "MERGE_HEAD", check=False)
        if merge_head.returncode != 0:
            self.out("Sem merge em andamento.")
            return

        self.out("Merge em andamento detectado. Mantendo README local.")
        conflict = self.git("diff", "--name-only", "--diff-filter=U", check=False).stdout.strip()
        if "README.md" in conflict.splitlines():
            self.git("checkout", "--ours", "--", "README.md")
            self.git("add", "--", "README.md")
        self.git("-c", "user.name=Rafael Breviglieri", "-c", "user.email=rafael@local",
                 "commit", "--no-edit", check=False)

    def get_credentials(self):
        user = self.user.get().strip()
        token = self.token.get().strip()
        if not user or not token:
            raise RuntimeError("Informe usuário e token.")
        return user, token

    def publish(self):
        user, token = self.get_credentials()

        self.out("===> Configurando credenciais")
        self.approve_credentials(user, token)

        self.out("===> Preparando repositório")
        self.git("config", "--local", "user.name", "Rafael Breviglieri")
        self.git("config", "--local", "user.email", "rafael@local")
        self.git("remote", "remove", "origin", check=False)
        self.git("remote", "add", "origin", f"https://github.com/{REPO}.git")

        self.out("===> Finalizando merge pendente, se houver")
        self.finish_merge_if_needed()

        self.out("===> Integrando com o GitHub")
        self.git("fetch", "origin")
        self.git("pull", "--no-rebase", "origin", BRANCH_REMOTE, "--allow-unrelated-histories", check=False)
        self.finish_merge_if_needed()

        self.out("===> Adicionando arquivos pendentes")
        self.git("add", "-A")
        staged = self.git("diff", "--cached", "--name-only").stdout.strip()
        if staged:
            self.out(f"Arquivos alterados:\n{staged}")
            self.git("-c", "user.name=Rafael Breviglieri", "-c", "user.email=rafael@local",
                     "commit", "-m", "Publica MMRota com script de upload e limpeza")

        status = self.git("status", "--porcelain").stdout.strip()
        if status:
            raise RuntimeError(f"Arquivos ainda pendentes:\n{status}")

        self.out("===> Enviando código e tags")
        self.git("push", "-u", "origin", f"{BRANCH_LOCAL}:{BRANCH_REMOTE}")
        self.git("push", "origin", "--tags")

        self.out("===> Publicando APK")
        self.publish_release(token)

        self.out("CONCLUÍDO")

    def publish_release(self, token: str):
        if not APK.exists():
            raise RuntimeError(f"APK não encontrado: {APK}")

        api = f"https://api.github.com/repos/{REPO}"
        release_data = json.dumps({
            "tag_name": TAG,
            "name": "MMRota 1.0.0",
            "body": "Primeira versão - calculadora de ganhos para motoristas de app",
        })
        releases_url = f"{api}/releases/tags/{TAG}"
        try:
            release = json.loads(self.api_request(token, releases_url))
            self.out(f"Release {TAG} já existe.")
        except RuntimeError as exc:
            if "HTTP 404" not in str(exc):
                raise
            self.out(f"Criando release {TAG}.")
            release = json.loads(self.api_request(token, f"{api}/releases", method="POST", data=release_data))

        release_id = release["id"]
        assets_url = f"{api}/releases/{release_id}/assets"
        existing = json.loads(self.api_request(token, assets_url))
        if any(asset.get("name") == APK.name for asset in existing):
            self.out(f"{APK.name} já está anexado à release {TAG}.")
            self.out(f"Download: https://github.com/{REPO}/releases/download/{TAG}/{APK.name}")
            return

        upload_url = (
            f"https://uploads.github.com/repos/{REPO}/releases/{release_id}/assets?name={APK.name}"
        )
        self.out(f"Enviando {APK.name} ({APK.stat().st_size / 1024 / 1024:.1f} MB).")

        boundary = uuid.uuid4().hex
        file_bytes = APK.read_bytes()
        body = (
            f"--{boundary}\r\n".encode() +
            f'Content-Disposition: form-data; name="file"; filename="{APK.name}"\r\n'.encode() +
            b"Content-Type: application/vnd.android.package-archive\r\n\r\n" +
            file_bytes + b"\r\n" +
            f"--{boundary}--\r\n".encode()
        )
        headers = {
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "mmrota-publisher",
            "Content-Type": f"multipart/form-data; boundary={boundary}",
        }
        req = Request(upload_url, data=body, headers=headers, method="POST")
        try:
            with urlopen(req, timeout=180) as response:
                response.read()
        except HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"HTTP {exc.code} em {upload_url}: {detail[:500]}") from exc
        self.out(f"Download: https://github.com/{REPO}/releases/download/{TAG}/{APK.name}")

    def api_request(self, token: str, url: str, method="GET", data=None):
        headers = {
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "mmrota-publisher",
        }
        body = None if data is None else (data if isinstance(data, bytes) else data.encode())
        if body is not None:
            headers["Content-Type"] = "application/json"
        req = Request(url, data=body, headers=headers, method=method)
        try:
            with urlopen(req, timeout=60) as response:
                return response.read().decode("utf-8", errors="replace")
        except HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"HTTP {exc.code} em {url}: {detail[:500]}") from exc

    def remove_collaborator(self, token: str):
        url = f"https://api.github.com/repos/{REPO}/collaborators/{COLLABORATOR_TO_REMOVE}"
        self.api_request(token, url, method="DELETE")
        self.out(f"Collaborator {COLLABORATOR_TO_REMOVE} removido do repositório.")

    def start_remove_collaborator(self):
        if self.running:
            return
        if not messagebox.askyesno(
            "Confirmar",
            f"Revogar o acesso de {COLLABORATOR_TO_REMOVE} ao repositório {REPO}?",
        ):
            return

        try:
            _, token = self.get_credentials()
        except RuntimeError as exc:
            messagebox.showerror("Erro", str(exc))
            return

        def action():
            self.out(f"===> Removendo colaborador {COLLABORATOR_TO_REMOVE}")
            self.remove_collaborator(token)
            messagebox.showinfo("Sucesso", f"{COLLABORATOR_TO_REMOVE} removido.")

        self.start_worker(action, disable=(self.remove_collaborator_btn,))

    def start(self):
        if self.running:
            return
        self.get_credentials()
        self.start_worker(self.publish, disable=(self.run_btn,))

    def start_worker(self, action, disable=()):
        self.running = True
        for button in disable:
            button.config(state="disabled")
        self.log.config(state="normal")
        self.log.delete("1.0", tk.END)
        self.log.config(state="disabled")

        import threading

        def worker():
            try:
                action()
            except Exception as exc:
                self.out(f"ERRO: {exc}")
                messagebox.showerror("Erro", str(exc))
            finally:
                self.running = False
                for button in disable:
                    button.config(state="normal")

        threading.Thread(target=worker, daemon=True).start()


if __name__ == "__main__":
    root = tk.Tk()
    App(root)
    root.mainloop()
