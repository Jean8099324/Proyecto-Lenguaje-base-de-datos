"""Supervisor de la instancia 2: compila cambios de src/main y pom.xml y publica el estado del indicador.

Mismas mejoras de velocidad que el entorno local de la laptop:
- revisa los archivos cada 0,4 s con os.scandir (pocos milisegundos) y espera solo 0,3 s sin cambios;
- recursos (JS, CSS, plantillas) se copian a target/classes sin Maven ni reinicio;
- solo CSS: las páginas cambian las hojas de estilo sin recargarse (campo "css" del estado).
Java, pom.xml y application*.properties siguen pasando por Maven y DevTools.

El estado también lleva lo que se está ejecutando (pasos, commit, archivos y un log filtrado) para la página
de mantenimiento que nginx muestra mientras la aplicación no responde (/_rv-preview/mantenimiento.html).
"""
import collections
import json
import re
import os
import shutil
import subprocess
import time
import urllib.request
from pathlib import Path

REPO = Path('/opt/rescatevial/repo')
STATUS = Path(os.environ.get('RV_ESTADO', '/var/lib/rescatevial-preview/estado.json'))
MARKER = REPO / 'target/classes/.browser-reload'
MAVEN = ['/usr/bin/mvn', '-B', '-ntp', '-DskipTests', 'compile']
# OMITIDO: valor privado de la instancia

# Detalle para la página de mantenimiento.
eventos = collections.deque(maxlen=14)
salida_maven = collections.deque(maxlen=80)
detalle = {'fase_desde': time.time(), 'commit': None, 'cambios': [], 'total_cambios': 0, 'log': []}
fase_actual = None
ultima_revision = None

# El log que se publica es solo de la aplicación, sin peticiones de usuarios ni datos sensibles.
ANSI = re.compile(r'\x1b\[[0-9;]*m')
SPRING = re.compile(r'^\d{4}-\d\d-\d\dT(\d\d:\d\d:\d\d)\S*\s+(\w+)\s+\d+\s+---\s+\[[^\]]*\]\s+\[[^\]]*\]\s+(\S+)\s*:\s?(.*)$')
OMITIR = re.compile(r'RequestTimingFilter|AUTH_FLOW|traceId=|SessionIdGenerator', re.I)
SECRETOS = [
    (re.compile(r'(?i)\b(password|passwd|clave|contrase\w*|secret|token|api[_-]?key|authorization)\b(\s*[=:]\s*)\S+'), r'\1\2***'),
    (re.compile(r'(?i)AIza[0-9A-Za-z_\-]{20,}|sk-[0-9A-Za-z_\-]{16,}'), '***'),
    (re.compile(r'[\w.+-]+@[\w-]+\.[\w.-]+'), '***@***'),
    (re.compile(r'(?i)(jdbc:[a-z]+:[^\s@]*?)[^\s/@:]+/[^\s@]+@'), r'\1***@'),
    (re.compile(r'\?[^\s"]+'), '?…'),
]


def limpiar(linea):
    linea = ANSI.sub('', linea).rstrip()
    linea = linea.replace(str(REPO) + '/', '').replace('/var/lib/rescatevial', '~')
    m = SPRING.match(linea)
    if m:
        hora, nivel, clase, mensaje = m.groups()
        linea = f'{nivel:<5} {clase.rsplit(".", 1)[-1]}: {mensaje}'
    for patron, reemplazo in SECRETOS:
        linea = patron.sub(reemplazo, linea)
    return linea[:240]


def log_aplicacion():
    try:
        r = subprocess.run(['journalctl', '-u', 'rescatevial.service', '-n', '300', '-o', 'cat', '--no-pager',
                            '--since', time.strftime('%Y-%m-%d %H:%M:%S', time.localtime(detalle['fase_desde'] - 5))],
                           capture_output=True, text=True, timeout=5)
        lineas = [limpiar(l) for l in r.stdout.splitlines() if l.strip() and not OMITIR.search(l)]
        lineas = [l for l in lineas if l.strip() not in ('', '[INFO]')]
    except Exception:
        lineas = []
    return lineas[-80:]


def evento(texto):
    eventos.append({'t': time.time(), 'texto': texto})
    print(texto, flush=True)


def leer_commit():
    try:
        r = subprocess.run(['git', '-C', str(REPO), 'log', '-1', '--format=%h%x1f%s%x1f%ct'],
                           capture_output=True, text=True, timeout=5)
        corto, mensaje, fecha = r.stdout.strip().split('\x1f')
        return {'hash': corto, 'mensaje': mensaje[:120], 'fecha': int(fecha)}
    except Exception:
        return None


def publish(phase, revision=None):
    global fase_actual, ultima_revision
    if revision is None:
        revision = MARKER.read_text().strip() if MARKER.exists() else (ultima_revision or 'initial')
    ultima_revision = revision
    if phase != fase_actual:
        fase_actual = phase
        detalle['fase_desde'] = time.time()
    if phase in ('restarting', 'unavailable'):
        detalle['log'] = log_aplicacion()
    elif phase == 'compiling':
        detalle['log'] = [limpiar(l) for l in salida_maven]
    elif phase == 'error':
        detalle['log'] = [limpiar(l) for l in salida_maven] or ['Maven terminó con error.']
    estado = {'phase': phase, 'revision': revision, 'css': css_token, 'ahora': time.time(),
              'eventos': list(eventos), **detalle}
    temp = STATUS.with_suffix('.tmp')
    temp.write_text(json.dumps(estado, ensure_ascii=False))
    temp.replace(STATUS)


def ready():
    try:
        with urllib.request.urlopen('http://127.0.0.1:8080/login', timeout=3) as response:
            return response.status == 200
    except Exception:
        return False


def snapshot():
    result = {}
    corte = len(str(REPO)) + 1

    def recorrer(carpeta):
        try:
            with os.scandir(carpeta) as entradas:
                for e in entradas:
                    try:
                        if e.is_dir(follow_symlinks=False):
                            recorrer(e.path)
                        elif e.is_file(follow_symlinks=False):
                            st = e.stat(follow_symlinks=False)
                            result[e.path[corte:]] = (st.st_mtime_ns, st.st_size)
                    except FileNotFoundError:
                        pass
        except FileNotFoundError:
            pass
    recorrer(str(REPO / 'src' / 'main'))
    try:
        st = (REPO / 'pom.xml').stat()
        result['pom.xml'] = (st.st_mtime_ns, st.st_size)
    except FileNotFoundError:
        pass
    return result


def solo_recursos(changed):
    return all(Path(n).is_relative_to('src/main/resources') and not Path(n).name.startswith('application')
               for n in changed)


def main():
    global css_token
    detalle['commit'] = leer_commit()
    evento('Supervisor iniciado; esperando a la aplicación.')
    publish('restarting')
    last = snapshot()
    pending = True
    startup_at = time.monotonic()
    next_check = 0.0
    print('Vigilando src/main y pom.xml', flush=True)
    while True:
        time.sleep(0.4)
        now = time.monotonic()
        if now >= next_check:
            # Mientras arranca se pregunta cada 1 s; ya lista, cada 3 s para detectar caídas externas.
            next_check = now + (1 if pending else 3)
            if pending and ready():
                # Al arrancar el supervisor con la app ya funcionando se conserva la revisión: las pestañas no recargan.
                arranque_sin_cambios = now - startup_at < 5 and MARKER.exists() and not detalle['total_cambios']
                revision = MARKER.read_text().strip() if arranque_sin_cambios else str(time.time())
                publish('ready', revision)
                MARKER.parent.mkdir(parents=True, exist_ok=True)
                MARKER.write_text(revision)
                pending = False
                next_check = now + 3
                evento(f'Aplicación lista en {now - startup_at:.0f} s.')
                publish('ready', revision)
            elif pending and now - startup_at > 180:
                if fase_actual != 'unavailable':
                    evento('La aplicación no respondió en 3 minutos.')
                publish('unavailable')
            elif pending:
                # Mientras arranca se refresca el log para la página de mantenimiento.
                publish(fase_actual if fase_actual in ('restarting', 'unavailable') else 'restarting')
            elif not ready():
                evento('La aplicación dejó de responder; esperando a que vuelva.')
                publish('restarting')
                pending = True
                startup_at = now
        current = snapshot()
        if current == last:
            continue
        # Solo se actúa cuando nada cambió durante 0,3 s (git terminó de escribir).
        time.sleep(0.3)
        if snapshot() != current:
            continue
        changed = {p for p in set(last) | set(current) if last.get(p) != current.get(p)}
        print('Cambios: ' + ', '.join(sorted(changed)), flush=True)
        commit = leer_commit()
        if commit and commit != detalle['commit']:
            detalle['commit'] = commit
            evento(f'Cambios recibidos de GitHub: {commit["hash"]} «{commit["mensaje"]}».')
        detalle['cambios'] = sorted(changed)[:12]
        detalle['total_cambios'] = len(changed)
        evento(f'{len(changed)} archivo(s) modificado(s).')
        if solo_recursos(changed):
            for name in changed:
                destino = REPO / 'target/classes' / Path(name).relative_to('src/main/resources')
                origen = REPO / name
                if origen.is_file():
                    destino.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(origen, destino)
                else:
                    destino.unlink(missing_ok=True)
            last = current
            solo_css = all(n.lower().endswith('.css') and (REPO / n).is_file() for n in changed)
            if solo_css:
# OMITIDO: valor privado de la instancia
                publish('ready' if not pending else 'restarting')
                evento('Estilos actualizados sin recargar.')
            elif not pending:
                revision = str(time.time())
                publish('ready', revision)
                MARKER.write_text(revision)
                evento('Plantillas y recursos copiados sin reiniciar.')
            continue
        evento('Compilando con Maven…')
        salida_maven.clear()
        publish('compiling')
        inicio = time.monotonic()
        proceso = subprocess.Popen(MAVEN, cwd=REPO, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        for linea in proceso.stdout:
            print(linea, end='', flush=True)
            if linea.strip() and linea.strip() != '[INFO]':
                salida_maven.append(linea)
                publish('compiling')
        result = proceso.wait()
        last = current
        if result:
            evento('Error de compilación; se mantiene la versión anterior.')
            publish('error')
            continue
        evento(f'Compilación correcta en {time.monotonic() - inicio:.0f} s.')
        # Quitar salidas de archivos borrados para que no sigan en el classpath.
        for name in changed:
            p = Path(name)
            if name in current:
                continue
            if p.is_relative_to('src/main/resources'):
                (REPO / 'target/classes' / p.relative_to('src/main/resources')).unlink(missing_ok=True)
            if p.is_relative_to('src/main/java') and p.suffix == '.java':
                output = REPO / 'target/classes' / p.relative_to('src/main/java').with_suffix('.class')
                output.unlink(missing_ok=True)
                for inner in output.parent.glob(output.stem + '$*.class'):
                    inner.unlink()
        evento('Reiniciando la aplicación…' if 'pom.xml' not in changed
               else 'pom.xml cambió: reinicio completo del servicio…')
        publish('restarting')
        if 'pom.xml' in changed:
            subprocess.run(['sudo', '-n', '/usr/bin/systemctl', 'stop', 'rescatevial.service'])
            subprocess.run(['sudo', '-n', '/usr/bin/systemctl', 'start', 'rescatevial.service'])
        else:
            (REPO / 'target/classes/.reloadtrigger').write_text(str(time.time()))
        time.sleep(2)
        pending = True
        startup_at = time.monotonic()
        next_check = 0.0


if __name__ == '__main__':
    main()
