"""Cross-check compiled overlays, APK contents, Android release and final archive metadata."""
from image import root,Ext4,clock_fonts_xml,CLOCK_FONT
from vos_clock import MARKER, KEYS
from vos_apex import verify_apk, run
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
    assert fs.read(clock)==(root/'src/Common/assets/VosSystemClock.ttf').read_bytes()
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
    expected={'android.permission.WRITE_SECURE_SETTINGS','android.permission.INSTALL_DYNAMIC_SYSTEM'}
    assert granted==expected
    manifest=sp.check_output(['.build/android-15/aapt2','dump','xmltree','work/vOSStudio.apk','--file','AndroidManifest.xml'],text=True)
    for name in expected:assert '"'+name+'"' in manifest,name
    for name in ('SET_WALLPAPER_COMPONENT','BIND_WALLPAPER','LockWallpaper','BIND_NOTIFICATION_LISTENER_SERVICE'):
        assert name not in manifest,name
    assert 'string/focal_area_target' not in resources('work/vOSShell.apk')
    assert '".DsuActivity"' in manifest and '"com.android.dynsystem"' in manifest
    provider=manifest.split('E: provider ',1)[1].split('E: ',1)[0]
    assert '".DsuProvider"' in provider and '"org.vos.studio.dsu"' in provider
    assert re.search(r':exported\(0x[0-9a-f]+\)=false',provider)
    assert re.search(r':grantUriPermissions\(0x[0-9a-f]+\)=true',provider)
    assert 'android.permission.MANAGE_DYNAMIC_SYSTEM' not in manifest
    assert 'android.permission.MANAGE_EXTERNAL_STORAGE' not in manifest
    with zipfile.ZipFile('work/vOSStudio.apk') as z:
        dex=z.read('classes.dex')
        for marker in (b'DsuActivity;',b'DsuStatus;',b'DsuImage;',b'DsuProvider;',
                       b'com.android.dynsystem.VerificationActivity',b'android.os.image.action.START_INSTALL',
                       b'KEY_SYSTEM_SIZE',b'KEY_USERDATA_SIZE',b'KEY_ONE_SHOT',b'KEY_ENABLE_WHEN_COMPLETED'):
            assert marker in dex,marker
    print('Studio lock clock, DSU handoff, private provider and privileged permissions OK')

def check_clock_dex(merged, folder):
    # Check actual definitions and call sites. Method references alone also
    # appear in a stock ViewGroup's string table.
    dex=Path(folder)/'classes4.dex'
    dex.write_bytes(merged)
    dump=run('.build/android-15/dexdump','-d','-n',dex).decode(errors='replace')
    classes=set(re.findall(r"Class descriptor\s*:\s*'L([^']+);'",dump))
    host='com/android/systemui/shared/clocks/view/FlexClockViewGroup'
    for name in (host,'org/vos/systemui/VosKeyguardClock','org/vos/systemui/ClockEditSession',
                 'org/vos/systemui/ClockPlacement','org/vos/glass/DigitGlass',
                 'org/vos/glass/LockLayout','org/vos/glass/ClockTransform'):
        assert name in classes,name
    for setting in ('vos_lock_design','vos_keyguard_hold_edit'):
        assert f'"{setting}"' in dump,setting
    prefix=host.replace('/','.')+'.'
    for method in ('drawDigits','measureDigitSize','dozeDigits'):
        assert prefix+method+':' in dump,method
    signature=':(Landroid/view/MotionEvent;)Z'
    for method,callback in (('onInterceptTouchEvent','intercept'),('onTouchEvent','touch')):
        _,found,tail=dump.partition(prefix+method+signature)
        assert found,method
        body=tail.partition('\n\n')[0]
        assert 'Lorg/vos/systemui/VosKeyguardClock;.'+callback+signature in body,method
        assert 'Landroid/view/ViewGroup;.'+method+signature in body,method

def check_systemui(d, folder):
    name='maltose' if d=='maltose' else 'gsi'
    path='work/maltose/system_ext.vos.img' if d=='maltose' else (
         'work/gsi/system.vos.img' if d=='gsi' else 'work/begonia/system.img')
    fs=Ext4(path)
    prefix='' if d=='maltose' else '/system/system_ext'
    systemui=Path('work/sysui',name,'SystemUI.apk')
    assert fs.read(prefix+'/priv-app/SystemUI/SystemUI.apk')==systemui.read_bytes()
    assert not fs.exists(prefix+'/priv-app/SystemUI/oat')
    platform=digest(run('openssl','x509','-in',KEYS/'platform.x509.pem','-outform','DER'))
    assert verify_apk(systemui)==platform
    with zipfile.ZipFile(systemui) as z:
        assert z.read(MARKER)==b'1'
        check_clock_dex(z.read('classes4.dex'),folder)
    run('.build/android-15/dexdump','-c',systemui)
    if d=='maltose':
        fs.folder.rmdir()
        fs=Ext4('work/maltose/system.vos.img')
    for path in ('/system/bin/gsid','/system/etc/init/gsid.rc'):
        assert fs.exists(path),path
    service=Path(folder)/'DynamicSystemInstallationService.apk'
    service.write_bytes(fs.read('/system/priv-app/DynamicSystemInstallationService/'+service.name))
    assert verify_apk(service)==platform
    manifest=run('.build/android-15/aapt2','dump','xmltree',service,'--file','AndroidManifest.xml')
    for value in (b'com.android.dynsystem',b'VerificationActivity',b'android.permission.INSTALL_DYNAMIC_SYSTEM'):
        assert value in manifest,value
    apk=Path(folder)/'framework-res.apk'
    apk.write_bytes(fs.read('/system/framework/framework-res.apk'))
    assert verify_apk(apk)==platform
    fs.folder.rmdir()
    print(d,'SystemUI matches compiled APK and framework signer',digest(systemui.read_bytes()))

check_lock()
with tempfile.TemporaryDirectory(dir='work') as tmp:
    for target in ('maltose','gsi','begonia'):
        check_systemui(target,tmp)
    for target in ('maltose','gsi'):
        for app,path in [('Framework','/system/framework/framework-res.apk'),('Shell','/priv-app/SystemUI/SystemUI.apk')]:
            part='system'
            if app=='Shell':
                if target=='maltose':part='system_ext'
                else:path='/system/system_ext'+path
            fs=Ext4(f'work/{target}/{part}.vos.img')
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
