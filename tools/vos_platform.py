"""Issue a new vOS test platform. Always work on a private copy of a partition.

Apply after trimming and before generating AVB metadata. Map exactly the APKs
signed by that base's platform certificate. Compare the whole inventory again
before accepting the partition. No keys are copied to Android.
"""
import json
from pathlib import Path
import re
import sys
import tempfile
import xml.etree.ElementTree as ET

import vos_apex
import vos_clock
import vos_fsverity
from image import root
from vos_apex import digest, require, run, sign, verify_apk
from vos_clock import BASES, KEYS
from vos_inventory import inventory

COUNTS = {'gsi': 66, 'system': 44, 'system_ext': 20, 'product': 3, 'vendor': 0}
MANIFEST = '/system/etc/security/fsverity/BuildManifest.apk'
FRAMEWORK = '/system/framework/framework-res.apk'


def policy(fs, path, old, der):
    data = fs.read(path)
    doc = ET.fromstring(data)
    platforms = [s.get('signature') for s in doc.findall('signer')
                 if s.find("./seinfo[@value='platform']") is not None]
    require(len(platforms) == 1 and digest(bytes.fromhex(platforms[0])) == old,
            'Unknown SELinux platform signer')
    pattern = platforms[0].encode()
    require(data.count(pattern) == 1, 'Unexpected platform mapping')
    fs.write(path, data.replace(pattern, der.hex().encode()))


def verity(fs, tmp, before, after):
    out = tmp/'new-manifest.apk'
    orig = tmp/'BuildManifest.apk'
    orig.write_bytes(fs.read(MANIFEST))
    orig.with_suffix('.apk.idsig').write_bytes(fs.read(MANIFEST+'.idsig'))
    args = [sys.executable, root/'tools/vos_manifest.py', orig, before/FRAMEWORK[1:],
            after/FRAMEWORK[1:], out, '--cert', KEYS/'build-manifest.x509.pem',
            '--old-root', before, '--new-root', after]
    print(run(*args, '--key', KEYS/'build-manifest.pk8').decode().strip())
    run(*args, '--verify')
    fs.write(MANIFEST, out)
    fs.write(MANIFEST+'.idsig', out.with_suffix('.apk.idsig'))
    return verify_apk(out)


def issue(fs, target, part):
    old = BASES[target][1]
    ident = 'gsi' if target == 'gsi' else part
    der = run('openssl', 'x509', '-in', KEYS/'platform.x509.pem', '-outform', 'DER')
    new = digest(der)
    require(new != old, 'Expected a new vOS platform')
    original = inventory(fs.img)
    apps = [k for k,v in original.items() if v == old]
    require(len(apps) == COUNTS[ident], f'Unexpected platform APK count for {ident}: {len(apps)}')
    expected = dict(original)
    print(f'{ident}: issuing {len(apps)} platform APKs for {new}', flush=True)
    with tempfile.TemporaryDirectory(dir=fs.img.parent) as temp:
        tmp = Path(temp)
        before, after = tmp/'before', tmp/'after'
        if part == 'system':
            policy(fs, '/system/etc/selinux/plat_mac_permissions.xml', old, der)
        if part == 'vendor':
            policy(fs, '/etc/selinux/vendor_mac_permissions.xml', old, der)
        for path in apps:
            require(re.fullmatch(r'/[\w.+/@=-]+\.apk', path) and '..' not in path, 'Unsafe archive path')
            src, dst = before/path[1:], after/path[1:]
            src.parent.mkdir(parents=True, exist_ok=True)
            dst.parent.mkdir(parents=True, exist_ok=True)
            src.write_bytes(fs.read(path))
            print('Platform', path, flush=True)
            if path.endswith('/SystemUI/SystemUI.apk'):
                apk = vos_clock.build(src, target)
                require(verify_apk(apk) == new, 'SystemUI signing error')
                dst.write_bytes(apk.read_bytes())
                # ART regenerates this for the new DEX at boot.
                oat = path.rsplit('/',1)[0]+'/oat'
                if fs.exists(oat):
                    fs.rm(oat)
                    fs.removals.append(oat)
            else:
                require(sign(src, dst, 'platform', KEYS, 4) == new, path)
            fs.write(path, dst)
            expected[path] = new
            sidecar = path+'.fsv_meta'
            if fs.exists(sidecar):
                require(fs.read(sidecar) == vos_fsverity.metadata(src), sidecar)
                fs.write(sidecar, vos_fsverity.metadata(dst))
            else:
                src.unlink()
                dst.unlink()
        if part == 'system':
            if target == 'gsi':
                expected[MANIFEST] = verity(fs, tmp, before, after)
            for module in vos_apex.TARGETS:
                path = '/system/apex/'+module+'.apex'
                src = path if fs.exists(path) else path[:-5]+'.capex'
                data = vos_apex.build(fs.read(src), module, old, KEYS, tmp)
                if src != path:
                    fs.rm(src)
                    fs.removals.append(src)
                fs.write(path, data, context='u:object_r:system_file:s0')
                print('APEX verified', path, flush=True)
    result = inventory(fs.img)
    require(result == expected and old not in result.values(), 'Inconsistent platform signing map')
    summary = {'target':target, 'partition':part, 'certificate':new,
               'platform':apps, 'apk_count':len(result)}
    (fs.img.parent/(part+'.signers.json')).write_text(json.dumps(summary, indent=2)+'\n')
    print(ident, 'verified all', len(result), 'APK signatures', flush=True)
