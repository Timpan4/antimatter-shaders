#!/usr/bin/env python3
"""Builds this edition of Antimatter Shaders:  python3 build.py FOLDER_OF_ANTIMATTER
FOLDER_OF_ANTIMATTER is a checkout of antimatter on the branch of the same name, built with its own build.py.

edition.json         which Minecraft, which mod loader, whether the loader has names of its own for Minecraft
src/main/java        Antimatter Shaders
src/main/resources   texts, shaders of its own, the list of patches, the description for the loader
libs                 the API of Distant Horizons to compile against (editions for a loader only)
src/installer        what runs on a double-click (edition without a mod loader only)"""
import sys; sys.dont_write_bytecode = True
import json, os, shutil, subprocess as sp, zipfile
from pathlib import Path

R = Path(__file__).resolve().parent
E = json.loads((R/'edition.json').read_text())
OUT = R/'build'
if len(sys.argv) < 2: sys.exit(__doc__)
core = Path(sys.argv[1]).resolve()/'build/addon.json'
if not core.exists(): sys.exit(f'{core} is missing: build Antimatter there first (python3 build.py)')
C = json.loads(core.read_text())
if (C['minecraft'], C['loader']) != (E['minecraft'], E['loader']): sys.exit(f"That is Antimatter for {C['minecraft']} {C['loader']}, this needs {E['minecraft']} {E['loader']}")
JAVA_HOME = os.environ.get('JAVA_HOME')
JAVA, JAVAC = ((str(Path(JAVA_HOME)/'bin'/n) for n in ('java', 'javac')) if JAVA_HOME else ('java', 'javac'))


def javac(to, cp, files, release):
    shutil.rmtree(to, ignore_errors=True)
    to.mkdir(parents=True)
    args = to.with_name(to.name+'.args')
    args.write_text('\n'.join('"'+str(f).replace('\\', '/')+'"' for f in files))
    r = sp.run([JAVAC, '--release', release, '-proc:none', '-nowarn', '-Xlint:-options', '-encoding', 'UTF-8', '-d', str(to), *(['-cp', os.pathsep.join(cp)] if cp else []), '@'+str(args)], capture_output=True, text=True)
    if r.returncode: sys.exit(r.stderr[-6000:])
    return to


classes = javac(OUT/'classes', C['compile']+[str(f) for f in sorted((R/'libs').glob('*.jar'))], sorted((R/'src/main/java').rglob('*.java')), C['java'])
moved = OUT/'moved'
shutil.rmtree(moved, ignore_errors=True)
sp.run([JAVA, '-cp', os.pathsep.join(C['move']), 'Move', C['classes'], str(classes), str(moved)], check=True)   # Antimatter's stand-ins for loader types have a package of ours
if E.get('rename'):   # the loader has names of its own for Minecraft: those Antimatter's build has made
    B = core.parent; raw, done, names = OUT/'named.jar', OUT/'running.jar', B/'names-all.tiny'
    sys.path.insert(0, str(B.parent/'tools'))
    from deps import Deps
    sp.run([JAVA, '-cp', os.pathsep.join(C['move']), 'Strings', str(names), str(moved), str(OUT/'table.txt')], check=True)
    if (OUT/'table.txt').read_text().strip(): sys.exit('a class of Minecraft is looked up by its name: '+(OUT/'table.txt').read_text()[:500])
    with zipfile.ZipFile(raw, 'w') as z:
        for f in sorted(moved.rglob('*.class')): z.write(f, f.relative_to(moved).as_posix())
    done.unlink(missing_ok=True)
    sp.run([JAVA, '-cp', os.pathsep.join([C['move'][0], *map(str, Deps(B/'deps', JAVA).remapper())]), 'Remap', *map(str, [names, raw, done, B/'antimatter-named.jar']), *C['compile'][1:], *(str(f) for f in sorted((R/'libs').glob('*.jar')))], check=True)
    moved = OUT/'running'
    shutil.rmtree(moved, ignore_errors=True)
    with zipfile.ZipFile(done) as z: z.extractall(moved)
folders = [moved, R/'src/main/resources']
if (R/'src/installer').exists(): folders.insert(1, javac(OUT/'installer', [], sorted((R/'src/installer/java').rglob('*.java')), '8'))
jar, seen = OUT/E['jar'], set()
with zipfile.ZipFile(jar, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    def put(name, data):
        if name not in seen:
            seen.add(name)
            z.writestr(zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0)), data, zipfile.ZIP_DEFLATED)
    if (R/'manifest.txt').exists(): put('META-INF/MANIFEST.MF', (R/'manifest.txt').read_bytes())
    for folder in folders:
        for f in sorted(folder.rglob('*')):
            if f.is_file(): put(f.relative_to(folder).as_posix(), f.read_bytes())
print(jar, round(jar.stat().st_size/1e6, 2), 'MB')
