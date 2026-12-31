"""Incremental SystemUI build for the two pinned open-source Lineage 24 inputs."""
from pathlib import Path
import tempfile
import zipfile
import sys
from image import root
from vos_apex import run, require, verify_apk, digest, entries, sign, TOOLS, JAR_SIGNATURE

BASES = {
    'gsi': ('412dbad427224a3880227d88c33bfb46ea5f26d72aae89486bca1470c6a524c5',
            '94a91c56a9741f705904855f4421298da9bee902c23d08f46fea3a668bfc7733'),
    'maltose': ('e5d727d79cfe0bd2658b4630dd193ad31efe1dd3dba68f4c3d48c0a31cac1e70',
                '59988fff31e2f85fbaddc5b37704be97d1c5b7db72a4fb2ed5f07b58ccf20ccf'),
}
BUILD = root/'work/sysui'
KEYS = root/'.keys/vos'
MARKER = 'assets/vos/keyguard-clock-api'


def build(source, target):
    sha, cert = BASES[target]
    require(digest(source.read_bytes()) == sha and verify_apk(source) == cert, 'Unknown SystemUI')
    dest = BUILD/target/'SystemUI.apk'
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        tmp = Path(tmp)
        print(run('java', '-cp', f'{BUILD}/lib/*:{BUILD}/bin', 'ClockLink',
                  source, BUILD/'classes.dex', tmp).decode(), end='')
        unsigned = tmp/'package.apk'
        with zipfile.ZipFile(source) as src, zipfile.ZipFile(unsigned, 'w') as dst:
            for info in src.infolist():
                name = info.filename
                if JAR_SIGNATURE.fullmatch(name):
                    continue
                if name == 'classes2.dex':
                    dst.write(tmp/name, name)
                else:
                    dst.writestr(name, src.read(info), compress_type=info.compress_type)
            dst.write(tmp/'classes4.dex', 'classes4.dex')
            dst.writestr(MARKER, b'1')
        signed = tmp/'SystemUI.apk'
        platform = sign(unsigned, signed, 'platform', KEYS, 4)
        after = entries(signed)
        for name, value in entries(source).items():
            if name != 'classes2.dex':
                require(after[name] == value, 'Unrelated payload changed: '+name)
        run(TOOLS/'dexdump', '-c', signed)
        for i in ('2','4'):
            require(after['classes'+i+'.dex'] == digest((tmp/('classes'+i+'.dex')).read_bytes()), 'dex mismatch')
        signed.replace(dest)
        print(target, 'SystemUI build', digest(dest.read_bytes()), 'platform', platform, flush=True)
        return dest


if __name__ == '__main__':
    build(Path(sys.argv[2]), sys.argv[1])
