import json
import os
import re
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import threading
import time
import urllib.request

ROOT = Path(__file__).resolve().parent
REPO = Path(r'C:\GitHub\Proyecto-Lenguaje-base-de-datos')
STATUS = ROOT / 'browser-sync' / 'estado.json'
STOP = ROOT / 'detener.flag'
MARKER = REPO / 'target/classes/.browser-reload'
children = []
logs = []
env = os.environ.copy()
jdk = Path(r'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.8-hotspot')
if jdk.exists():
    env['JAVA_HOME'] = str(jdk)
    env['PATH'] = str(jdk / 'bin') + os.pathsep + env['PATH']
MAVEN = shutil.which('mvn.cmd')

def listening(port):
    try:
        with socket.create_connection(('127.0.0.1', port), timeout=1):
            return True
    except OSError:
        return False

EVENTOS = []
FASE = {'phase': None, 'desde': time.time()}

def evento(texto):
    """Paso que se muestra en la página de mantenimiento (y en la consola del supervisor)."""
    EVENTOS.append({'t': time.time(), 'texto': texto})
    del EVENTOS[:-14]
    print(texto, flush=True)

def publish(phase, revision=None, log=None):
    revision = revision or (MARKER.read_text() if MARKER.exists() else 'initial')
    if FASE['phase'] != phase:
        FASE.update(phase=phase, desde=time.time())
    estado = {'phase': phase, 'revision': revision, 'eventos': EVENTOS, 'ahora': time.time(),
              'fase_desde': FASE['desde']}
    if log:
        estado['log'] = log
    temp = STATUS.with_suffix('.tmp')
    temp.write_text(json.dumps(estado, ensure_ascii=False), encoding='utf-8')
    # En Windows el reemplazo falla si otro proceso (browser-sync leyendo, el antivirus) tiene abierto el
    # archivo en ese instante: se reintenta en vez de dejar caer el supervisor.
    for intento in range(20):
        try:
            temp.replace(STATUS)
            return
        except PermissionError:
            time.sleep(0.05)
    print('No se pudo publicar el estado ' + phase, flush=True)

def launch(name, args):
    log = open(ROOT / (name + '.log'), 'a', encoding='utf-8')
    logs.append(log)
    proc = subprocess.Popen(args, cwd=REPO, env=env, stdout=log, stderr=subprocess.STDOUT,
                            creationflags=subprocess.CREATE_NO_WINDOW)
    children.append(proc)
    return proc

def compilar():
    """Maven sin archivo de log: la salida queda en memoria y los errores se muestran en el indicador."""
    proc = subprocess.Popen([MAVEN, '-B', '-DskipTests', 'compile'], cwd=REPO, env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                            encoding='utf-8', errors='replace', creationflags=subprocess.CREATE_NO_WINDOW)
    children.append(proc)
    salida = []
    lector = threading.Thread(target=lambda: salida.extend(l.rstrip() for l in proc.stdout), daemon=True)
    lector.start()
    return proc, salida, lector

def errores_maven(salida):
    """Solo las líneas [ERROR] (sin las de ayuda de Maven); si no hay, las últimas líneas de la salida."""
    raiz = ('/' + REPO.as_posix() + '/', str(REPO) + os.sep)
    errores = []
    for l in salida:
        if (not l.startswith('[ERROR]') or l.strip() == '[ERROR]' or 'Failed to execute goal' in l
                or any(t in l for t in ('Help 1', 'full stack trace', 'debug logging', 'please read the following',
                                        'Re-run Maven', 'For more information'))):
            continue
        for r in raiz:
            l = l.replace(r, '')
        if l not in errores:
            errores.append(l)
    return (errores or salida[-30:])[:60]

# VS Code (extensión Java de Red Hat) compila cada archivo al guardarlo, en ~1 s, y deja el .class en
# target/classes. El supervisor no compila de nuevo: espera ese .class y reinicia la app.
# Si el archivo tiene errores, VS Code igual escribe el .class, pero con el texto "Unresolved compilation
# problem": se lee de ahí y se muestra en el indicador sin reiniciar. Si VS Code está cerrado, se usa Maven.
CLASES = REPO / 'target' / 'classes'
ERROR_IDE = re.compile(rb'Unresolved compilation problems?:[^\x00-\x08\x0b-\x1f]*')

def clase_de(name):
    return CLASES / Path(name).relative_to('src/main/java').with_suffix('.class')

def errores_ide():
    """Errores que VS Code dejó dentro de los .class (uno por clase y mensaje)."""
    errores = []
    for c in CLASES.rglob('*.class'):
        try:
            datos = c.read_bytes()
        except OSError:
            continue
        if b'Unresolved compilation problem' not in datos:
            continue
        clase = c.relative_to(CLASES).with_suffix('').as_posix().replace('/', '.')
        for m in ERROR_IDE.finditer(datos):
            for linea in m.group().decode('utf-8', 'replace').splitlines()[1:] or ['(sin detalle)']:
                texto = '[ERROR] ' + clase + ': ' + linea.strip()
                if linea.strip() and texto not in errores:
                    errores.append(texto)
    detallados = [e for e in errores if not e.endswith('(sin detalle)')]
    return (detallados or errores)[:60]

def esperar_ide(changed):
    """Lista de errores (vacía si compiló bien) cuando VS Code compiló el cambio; None si corresponde Maven."""
    java = [n for n in changed if n.endswith('.java')]
    otros = [n for n in changed if not n.endswith('.java')]
    if not java or any(not Path(n).is_relative_to('src/main/java') or not (REPO / n).is_file() for n in java):
        return None
    if any(not Path(n).is_relative_to('src/main/resources') or Path(n).name.startswith('application')
           for n in otros):
        return None
    fuente = {n: (REPO / n).stat().st_mtime_ns for n in java}
    def listo(n):
        try:
            return clase_de(n).stat().st_mtime_ns >= fuente[n]
        except OSError:
            return False
    # 3 s para que VS Code empiece; si ninguno se actualizó, VS Code no está abierto.
    limite = time.monotonic() + 3
    while not any(listo(n) for n in java):
        if time.monotonic() > limite:
            return None
        time.sleep(0.2)
    limite = time.monotonic() + 30
    while not all(listo(n) for n in java):
        if time.monotonic() > limite:
            return None
        time.sleep(0.2)
    # VS Code también recompila las clases que usan las modificadas: esperar a que deje de escribir.
    desde = min(fuente.values())
    def recientes():
        r = {}
        for c in CLASES.rglob('*.class'):
            try:
                t = c.stat().st_mtime_ns
            except OSError:
                continue
            if t >= desde:
                r[c] = t
        return r
    previo = recientes()
    for _ in range(15):
        time.sleep(0.4)
        actual = recientes()
        if actual == previo:
            break
        previo = actual
    return errores_ide()

def ready():
    try:
        with urllib.request.urlopen('http://127.0.0.1:8080/login', timeout=2) as response:
            return response.status == 200
    except Exception:
        return False

# browser-sync se vigila: si se cae o deja de responder se vuelve a levantar,
# y si cambia su configuracion se reinicia para cargarla.
BS_CONFIG = [ROOT / 'browser-sync' / n for n in ('rescatevial.cjs', 'indicador.cjs')]

def config_stamp():
    return tuple(p.stat().st_mtime_ns if p.exists() else 0 for p in BS_CONFIG)

def bs_healthy():
    try:
        with urllib.request.urlopen('http://127.0.0.1:3000/_rv-preview/status', timeout=3) as response:
            return response.status == 200
    except Exception:
        return False

def pid_on_port(port):
    out = subprocess.run(['netstat', '-ano', '-p', 'TCP'], capture_output=True, text=True).stdout
    for line in out.splitlines():
        parts = line.split()
        if len(parts) >= 5 and parts[1].endswith(':%d' % port) and parts[3] == 'LISTENING':
            return int(parts[4])
    return None

def start_browser_sync():
    return launch('browser-sync', [shutil.which('node'), str(ROOT / 'browser-sync/node_modules/browser-sync/dist/bin.js'),
                                   'start', '--config', str(ROOT / 'browser-sync/rescatevial.cjs')])

def restart_browser_sync(reason):
    print('browser-sync: ' + reason + ', reiniciando', flush=True)
    pid = pid_on_port(3000)
    if pid:
        subprocess.run(['taskkill', '/PID', str(pid), '/T', '/F'], capture_output=True)
    for _ in range(20):
        if not listening(3000):
            break
        time.sleep(0.5)
    start_browser_sync()

def watch_browser_sync(stamp, failures):
    current = config_stamp()
    if current != stamp:
        restart_browser_sync('configuracion cambiada')
        return current, -5
    if bs_healthy():
        return stamp, 0
    failures += 1
    if failures >= 3:
        restart_browser_sync('no responde')
        return stamp, -5  # margen mientras arranca
    return stamp, failures

def snapshot():
    # os.scandir: en Windows la fecha y el tamaño vienen con el listado de la carpeta (sin una llamada por
    # archivo), así revisar todo cuesta pocos milisegundos y se puede hacer varias veces por segundo.
    result = {}
    corte = len(str(REPO)) + 1
    def recorrer(carpeta):
        try:
            with os.scandir(carpeta) as entradas:
                for e in entradas:
                    if e.is_dir(follow_symlinks=False):
                        recorrer(e.path)
                    elif e.is_file(follow_symlinks=False):
                        st = e.stat(follow_symlinks=False)
                        result[e.path[corte:]] = (st.st_mtime_ns, st.st_size)
        except FileNotFoundError:
            pass
    recorrer(str(REPO / 'src' / 'main'))
    try:
        st = (REPO / 'pom.xml').stat()
        result['pom.xml'] = (st.st_mtime_ns, st.st_size)
    except FileNotFoundError:
        pass
    return result

def main():
    # A loopback socket prevents duplicate supervisors, including launches from the IDE.
    lock = socket.socket()
    try:
        lock.bind(('127.0.0.1', 3083))
        lock.listen(1)
    except OSError:
        print('El entorno local ya esta iniciado.', flush=True)
        return
    STOP.unlink(missing_ok=True)
    publish('restarting')
    if not listening(3000):
        start_browser_sync()
    bs_stamp, bs_failures = config_stamp(), -5
    app = None
    def start_app():
        return launch('aplicacion', [MAVEN, '-B', '-Dmaven.test.skip=true', 'spring-boot:run',
            '-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8080 --spring.jpa.hibernate.ddl-auto=none --spring.sql.init.mode=never --spring.devtools.restart.trigger-file=.reloadtrigger --spring.devtools.livereload.enabled=false --spring.thymeleaf.cache=false --server.shutdown=immediate --server.servlet.session.persistent=true'])
    if '--ide' not in sys.argv and not listening(8080):
        app = start_app()
    last = snapshot()
    pending = True
    startup_at = time.monotonic()
    next_health = 0.0
    sin_puerto_desde = None  # desde cuándo nada escucha en el puerto 8080
    evento('Supervisor iniciado; esperando la aplicación…')
    try:
        while not STOP.exists():
            time.sleep(0.4)
            # Salud de browser-sync y de la app: cada 2 s, aunque los archivos se revisen más seguido.
            if time.monotonic() >= next_health:
                next_health = time.monotonic() + 2
                bs_stamp, bs_failures = watch_browser_sync(bs_stamp, bs_failures)
                check_app = True
            else:
                check_app = False
            if check_app:
                # Solo cuenta el puerto cerrado: con la app pausada en un punto de interrupción el puerto sigue
                # abierto y no debe tomarse como caída.
                if listening(8080):
                    sin_puerto_desde = None
                elif sin_puerto_desde is None:
                    sin_puerto_desde = time.monotonic()
                if not pending and sin_puerto_desde and time.monotonic() - sin_puerto_desde > 3:
                    evento('La aplicación dejó de responder.')
                    publish('restarting')
                    pending = True
                    startup_at = time.monotonic()
            if pending and check_app and ready():
                revision = str(time.time())
                evento(f'Aplicación lista en {time.monotonic() - startup_at:.0f} s.')
                publish('ready', revision)
                MARKER.parent.mkdir(parents=True, exist_ok=True)
                MARKER.write_text(revision)
                pending = False
            elif pending and check_app and sin_puerto_desde and time.monotonic() - sin_puerto_desde > 15:
                if FASE['phase'] != 'stopped':
                    evento('La aplicación está detenida: nada responde en el puerto 8080. '
                           'Iníciala desde VS Code (F5) o con Iniciar.ps1.')
                    publish('stopped')
            elif pending and check_app and time.monotonic() - startup_at > 180:
                if FASE['phase'] != 'unavailable':
                    evento('La aplicación lleva más de 3 minutos sin responder.')
                publish('unavailable')
            current = snapshot()
            if current == last:
                continue
            # Seguridad: solo se actúa cuando nada cambió durante 0,3 s (el editor terminó de guardar).
            time.sleep(0.3)
            if snapshot() != current:
                continue
            changed = {p for p in set(last) | set(current) if last.get(p) != current.get(p)}
            print('Cambios: ' + ', '.join(sorted(changed)), flush=True)
            if not all(Path(n).is_relative_to('src/main/resources') for n in changed):
                evento(f'Cambios recibidos: {len(changed)} archivo(s).')
            # Solo recursos (JS, CSS, plantillas, scripts SQL): se copian a target/classes y se recarga el
            # navegador al instante, sin Maven ni reinicio (Thymeleaf sin caché, recursos sin filtrado).
            # application*.properties sí necesita reinicio.
            if all(Path(n).is_relative_to('src/main/resources') and not Path(n).name.startswith('application')
                   for n in changed):
                for name in changed:
                    destino = REPO / 'target/classes' / Path(name).relative_to('src/main/resources')
                    origen = REPO / name
                    if origen.is_file():
                        destino.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copy2(origen, destino)
                    else:
                        destino.unlink(missing_ok=True)
                last = current
                # Solo CSS: browser-sync vigila target/classes/static/**/*.css y lo inyecta en la página abierta,
                # sin recargarla (no se pierde lo escrito ni la posición). Lo demás recarga la página.
                solo_css = all(n.lower().endswith('.css') and (REPO / n).is_file() for n in changed)
                if not pending and not solo_css:
                    revision = str(time.time())
                    publish('ready', revision)
                    MARKER.write_text(revision)
                print('CSS inyectado sin recargar.' if solo_css else 'Recursos copiados sin reiniciar.', flush=True)
                continue
            publish('compiling')
            inicio = time.monotonic()
            resultado = esperar_ide(changed)
            if resultado is not None:
                for name in changed:
                    if not name.endswith('.java'):
                        destino = CLASES / Path(name).relative_to('src/main/resources')
                        destino.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copy2(REPO / name, destino)
                last = current
                if resultado:
                    evento('VS Code compiló con errores; se mantiene la versión anterior.')
                    publish('error', log=resultado)
                    continue
                evento(f'Compilado por VS Code en {time.monotonic() - inicio:.1f} s. Reiniciando la aplicación…')
                publish('restarting')
                (CLASES / '.reloadtrigger').write_text(str(time.time()))
                time.sleep(2)
                pending = True
                startup_at = time.monotonic()
                continue
            evento('VS Code no compiló el cambio; compilando con Maven…')
            publish('compiling')
            compile_proc, salida, lector = compilar()
            while compile_proc.poll() is None and not STOP.exists():
                time.sleep(1)
            if STOP.exists():
                break
            lector.join(timeout=5)
            last = current
            if compile_proc.returncode:
                evento('Error al compilar con Maven; se mantiene la versión anterior.')
                publish('error', log=errores_maven(salida))
                continue
            for name in changed:
                p = Path(name)
                if name not in current and p.is_relative_to('src/main/resources'):
                    (REPO / 'target/classes' / p.relative_to('src/main/resources')).unlink(missing_ok=True)
                if name not in current and p.is_relative_to('src/main/java') and p.suffix == '.java':
                    output = REPO / 'target/classes' / p.relative_to('src/main/java').with_suffix('.class')
                    output.unlink(missing_ok=True)
                    for inner in output.parent.glob(output.stem + '$*.class'):
                        inner.unlink()
            evento('Compilación con Maven correcta. Reiniciando la aplicación…')
            publish('restarting')
            if 'pom.xml' in changed and app is not None and app.poll() is None:
                subprocess.run(['taskkill', '/PID', str(app.pid), '/T', '/F'], capture_output=True)
                app.wait()
                app = start_app()
            else:
                (REPO / 'target/classes/.reloadtrigger').write_text(str(time.time()))
            time.sleep(5)
            pending = True
            startup_at = time.monotonic()
    finally:
        publish('offline')
        for proc in reversed(children):
            if proc.poll() is None:
                subprocess.run(['taskkill', '/PID', str(proc.pid), '/T', '/F'], capture_output=True)
        for log in logs:
            log.close()
        STOP.unlink(missing_ok=True)
        lock.close()

if __name__ == '__main__':
    main()
