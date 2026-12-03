#!/usr/bin/env python3
"""Publica únicamente las IP con una conexión SSH abierta y autenticada."""
import ipaddress
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

DIRECTORIO = Path("/run/rescatevial-ssh-observacion")
ACEPTADA = re.compile(r"^Accepted \S+ for \S+ from (\S+) ")
PID = re.compile(r"\bpid=([0-9]+)\b")


def ip_valida(texto):
    try:
        direccion = ipaddress.ip_address(texto.strip("[]"))
        return str(getattr(direccion, "ipv4_mapped", None) or direccion)
    except ValueError:
        return None


def inicio_proceso(pid):
    try:
        estado = Path(f"/proc/{pid}/stat").read_text()
    except (FileNotFoundError, ProcessLookupError):
        return None
    campos = estado.rsplit(")", 1)[1].split()
    return int(campos[19]) * 1_000_000 // os.sysconf("SC_CLK_TCK")


def conexiones():
    salida = subprocess.check_output(
        ["/usr/bin/ss", "-Htnp", "state", "established", "( sport = :22 )"],
        text=True, timeout=3,
    )
    abiertas = {}
    for linea in salida.splitlines():
        campos = linea.split(maxsplit=4)
        if len(campos) < 5:
            continue
        direccion = ip_valida(campos[3].rsplit(":", 1)[0])
        if direccion:
            for pid in PID.findall(campos[4]):
                abiertas.setdefault(pid, set()).add(direccion)
    return abiertas


def autenticadas(abiertas, inicios, entradas):
    direcciones = set()
    for entrada in entradas:
        pid = entrada.get("_PID")
        inicio = inicios.get(pid)
        mensaje = entrada.get("MESSAGE")
        if inicio is None or not isinstance(mensaje, str):
            continue
        coincidencia = ACEPTADA.match(mensaje)
        if coincidencia is None or int(entrada.get("__MONOTONIC_TIMESTAMP", 0)) < inicio:
            continue
        direccion = ip_valida(coincidencia[1])
        if direccion in abiertas.get(pid, ()):
            direcciones.add(direccion)
    return direcciones


def consultar():
    abiertas = conexiones()
    if not abiertas:
        return set()
    inicios = {pid: inicio_proceso(pid) for pid in abiertas}
    resultado = subprocess.run(
        ["/usr/bin/journalctl", "--boot", "--unit=ssh.service", "--no-pager",
         "--output=json", "--grep=^Accepted ", *(f"_PID={pid}" for pid in abiertas)],
        capture_output=True, text=True, timeout=3, check=False,
    )
    if resultado.returncode != 0 and (
        resultado.returncode != 1 or resultado.stdout.strip() or resultado.stderr.strip()
    ):
        resultado.check_returncode()
    return autenticadas(abiertas, inicios, map(json.loads, resultado.stdout.splitlines()))


def publicar(direcciones):
    descriptor, nombre = tempfile.mkstemp(dir=DIRECTORIO)
    temporal = Path(nombre)
    try:
        with os.fdopen(descriptor, "w", encoding="ascii") as salida:
            os.fchmod(salida.fileno(), 0o640)
            for direccion in sorted(direcciones):
                salida.write(f"{direccion}\n")
        temporal.replace(DIRECTORIO / "activas")
    finally:
        temporal.unlink(missing_ok=True)


if __name__ == "__main__":
    publicar(consultar())
