"""Cross-check compiled overlays, APK contents, Android release and final archive metadata."""
from image import root,Ext4,clock_fonts_xml,CLOCK_FONT
import subprocess as sp, re,hashlib,zipfile,tempfile,os,json,shutil
from pathlib import Path
os.chdir(root)
def digest(b):return hashlib.sha256(b).hexdigest()
def resources(apk):
    dump=sp.check_output(['.build/android-15/aapt2','dump','resources',apk],text=True)
    return set(re.findall(r'resource 0x[a-f0-9]+ (\S+)',dump))
def checkfile(d,path):
    fs=Ext4(path)
    product='' if d=='maltose' else '/system/product'
    m=json.loads(Path('work/'+d+'/components.json').read_text())
    if not product:m=m['product']
    for p,h in m['files'].items():assert digest(fs.read(p))==h,p
    for p in m['removed']:assert not fs.exists(p),p
    for f in ('vOSStudio.apk','vOSHome.apk','vOSShell.apk','vOSFramework.apk'):
        location=next(p for p in m['files'] if p.endswith('/'+f))
        assert digest(Path('work',f).read_bytes())==m['files'][location]
        assert 'system_file:s0' in fs.info(location) and '0644' in fs.info(location)
    allow=product+'/etc/permissions/privapp-permissions-vOS.xml'
    assert fs.read(allow)==(root/'src/privapp-permissions-vOS.xml').read_bytes()
    assert 'system_file:s0' in fs.info(allow) and '0644' in fs.info(allow)
    clock=product+'/fonts/'+CLOCK_FONT
    assert fs.read(clock)==(root/'src/Common/assets'/CLOCK_FONT).read_bytes()
    assert 'system_file:s0' in fs.info(clock) and '0644' in fs.info(clock)
    config=fs.read(product+'/etc/fonts_customization.xml')
    assert config==clock_fonts_xml(config)
    print(d,'SystemUI clock family, font hash, permissions and SELinux label OK')
    prop=fs.read(product+'/etc/build.prop')
    assert all(line in prop for line in (b'ro.product.build.version.sdk=37\n',b'ro.product.build.version.release=17\n',b'ro.lineage.build.version=24.0\n',b'ro.product.vos.version=1.0\n'))
    print(d,'LineageOS 24.0 / Android 17 / SDK 37. APK hashes, modes, labels, config and removal list OK')
    shutil.rmtree(fs.folder)
def check_lock():
    import xml.etree.ElementTree as ET
    allow=ET.parse('src/privapp-permissions-vOS.xml')
    granted={p.attrib['name'] for p in allow.findall("./privapp-permissions[@package='org.vos.studio']/permission")}
    expected={'android.permission.SET_WALLPAPER_COMPONENT','android.permission.WRITE_SECURE_SETTINGS'}
    assert granted==expected
    manifest=sp.check_output(['.build/android-15/aapt2','dump','xmltree','work/vOSStudio.apk','--file','AndroidManifest.xml'],text=True)
    for name in expected|{'.LockWallpaper','android.permission.BIND_WALLPAPER','android.service.wallpaper.WallpaperService'}:
        assert '"'+name+'"' in manifest,name
    assert 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE' not in manifest
    assert 'string/focal_area_target' in resources('work/vOSShell.apk')
    print('Lock wallpaper service, permissions and SystemUI layout resource OK')

check_lock()
with tempfile.TemporaryDirectory(dir='work') as tmp:
    for target in ('maltose','gsi'):
        for app,path in [('Framework','/system/framework/framework-res.apk'),('Shell','/priv-app/SystemUI/SystemUI.apk')]:
            part='system'
            if app=='Shell':
                if target=='maltose':part='system_ext'
                else:path='/system/system_ext'+path
            fs=Ext4(f'work/{target}/{part}.orig.img')
            apk=Path(tmp)/'target.apk';apk.write_bytes(fs.read(path))
            r=resources(f'work/vOS{app}.apk')
            missing=r-resources(apk)
            assert not missing and r,(app,missing)
            print(target,app,len(r),'overlay names checked')
            shutil.rmtree(fs.folder)
    for target in ('maltose','begonia'):
        archive=next(Path('out').glob(f'*{target}*.zip'))
        with zipfile.ZipFile(archive) as z:
            assert z.testzip() is None
            meta=z.read('META-INF/com/android/metadata').decode()
            assert target in re.search(r'^pre-device=(.*)$',meta,flags=re.M)[1].split(',')
            if target=='begonia':
                assert z.read('vbmeta.img')==Path('work/begonia/vos-vbmeta.img').read_bytes()
                script=z.read('META-INF/com/google/android/updater-script').decode()
                assert all(x not in script for x in ('preloader','lk.img','recovery.img','format('))
                assert 'begoniain' in script and 'India' in script
            else:
                assert 'ota-type=AB' in meta and 'payload.bin' in z.namelist()
        print(target,'ZIP CRCs and metadata OK')
    checkfile('gsi','work/gsi/system.vos.img')
    checkfile('begonia','work/begonia/system.img')
    checkfile('maltose','work/maltose/product.vos.img')
print('These are offline checks only. Physical boot and telephony have not been tested.')
