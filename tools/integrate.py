#!/usr/bin/env python3
from vos_platform import issue
from image import Ext4,root,run,verify
import hashlib,io,os,re,sys,zipfile,subprocess,json
from pathlib import Path
os.chdir(root)
device=sys.argv[1]
assert device in ('gsi','maltose','begonia')
d=root/'work'/device
avb=root/'.build/avbroot'
key=root/'.keys/avb.pem'
def clone(a,b):
    run('cp','--reflink=auto',a,b)
def pack(name,img,metadata,sign=False):
    verify(img)
    opts=['-k',key] if sign else []
    run(avb,'avb','pack','-q','--input-info',metadata,'--input-raw',img,'-o',d/name,*opts)
    print('Packed',d/name,flush=True)
def secure(fs):
    rc='/system/etc/init/vndk.rc'
    s=fs.read(rc).decode()
    s=re.sub(r'^service phh_boot_adb [^\n]*\n(?:    [^\n]*\n)*','',s,flags=re.M)
    s='\n'.join(line for line in s.split('\n') if 'phh-boot-adb' not in line and 'phh_boot_adb' not in line)
    fs.write(rc,s.encode())
    fs.rm('/system/bin/phh-boot-adb.sh')
    fs.removals.append('/system/bin/phh-boot-adb.sh')
    f='/system/build.prop'
    props=fs.read(f).replace(b'persist.sys.usb.config=adb\n',b'persist.sys.usb.config=none\n')
    assert b'ro.build.version.sdk=37\n' in props and b'ro.secure=1\n' in props
    fs.write(f,props)
    assert b'ro.adb.secure=1' in fs.read('/system/system_ext/etc/build.prop')
    assert b'phh_boot_adb' not in fs.read(rc) and not fs.exists('/system/bin/phh-boot-adb.sh')
    # This ROM cannot accept updates from the GSI's parent distribution.
    for f in ('/system/etc/init/phh-ota.rc','/system/bin/phh-ota','/system/bin/ota.sh'):
        if fs.exists(f):fs.rm(f);fs.removals.append(f)
    cert=io.BytesIO()
    with zipfile.ZipFile(cert,'w') as z:z.write(root/'.keys/ota.x509.pem','vos.x509.pem')
    fs.write('/system/etc/security/otacerts.zip',cert.getvalue())
if device=='maltose':
    reports={}
    for part in ('system','system_ext','product','vendor'):
        img=d/(part+'.raw.img')
        clone(d/(part+'.orig.img'),img)
        fs=Ext4(img)
        if part!="vendor":fs.trim(['/system' if part=='system' else ''])
        if part=='product':
            fs.install('')
            assert b'ro.lineage.build.version=24.0' in fs.read('/etc/build.prop')
        issue(fs,device,part)
        fs.report(device)
        reports[part]=json.loads((d/'components.json').read_text())
        pack(part+'.vos.img',img,d/(part+'.toml'))
    (d/'components.json').write_text(json.dumps(reports,indent=2)+'\n')
elif device=='gsi':
    img=d/'system.raw.img'
    clone(d/'system.orig.img',img)
    fs=Ext4(img)
    fs.trim(['/system','/system/product','/system/system_ext'])
    secure(fs)
    fs.install('/system/product')
    assert b'ro.lineage.build.version=24.0' in fs.read('/system/product/etc/build.prop')
    issue(fs,device,'system')
    fs.report(device)
    pack('system.vos.img',img,d/'system.toml',True)
    check=d/'verify'
    check.mkdir(exist_ok=True)
    (check/'system.img').unlink(missing_ok=True)
    os.link(d/'system.vos.img',check/'system.img')
    run('avbtool','verify_image','--image',check/'system.img','--key',key)
    run(avb,'avb','verify','-i',check/'system.img','-p',root/'.keys/avb.pub','--fail-if-missing')
else:
    # The GSI system is combined only with begonia-specific boot, dtbo, firmware-independent vendor.
    img=d/'system.raw.img'
    clone(root/'work/gsi/system.raw.img',img)
    # The original begonia ext4 area ends at block 903007.
    run('resize2fs',img,'903007')
    assert img.stat().st_size==3698716672
    vendor=Ext4(d/'vendor.img')
    policy=vendor.read('/etc/selinux/plat_sepolicy_vers.txt').decode().strip()
    fcm=re.search('target-level="([0-9]+)"',vendor.read('/etc/vintf/manifest.xml').decode())[1]
    fs=Ext4(img)
    assert fs.exists('/system/etc/selinux/mapping/'+policy+'.cil')
    assert fs.exists('/system/etc/vintf/compatibility_matrix.'+fcm+'.xml')
    bp='/system/product/etc/build.prop'
    props=fs.read(bp).decode()
    props=props.replace('ro.lineage.device=generic_arm64','ro.lineage.device=begonia')
    props=props.replace('24.0-20261215-VANILLA-EXT4-GSI','24.0-20261215-vOS-begonia').replace('24-20261215-VANILLA-EXT4-GSI','24-20261215-vOS-begonia')
    props+='ro.product.vos.target=begonia\n'
    fs.write(bp,props.encode())
    # Retain model-specific hardware configuration from vendor. Respect native panel density.
    base=Ext4(d/'device.img')
    density=re.search(rb'^ro.sf.lcd_density=([0-9]+)$',base.read(bp),flags=re.M)
    if density:
        text=fs.read(bp)
        if b'ro.sf.lcd_density=' in text:text=re.sub(rb'^ro.sf.lcd_density=\d+',b'ro.sf.lcd_density='+density[1],text,flags=re.M)
        else:text+=b'ro.sf.lcd_density='+density[1]+b'\n'
        fs.write(bp,text)
    manifest=json.loads((root/'work/gsi/components.json').read_text())
    fs.entries={**manifest['files'],**fs.entries}
    fs.removals=manifest['removed']
    fs.report(device)
    template=(root/'work/gsi/system.toml').read_text()
    template=template.replace('image_size = 2800545792','image_size = 3758096384',1)
    (d/'port.toml').write_text(template)
    pack('system.img',img,d/'port.toml',True)
    args=[]
    for part in ('boot','dtbo','system','vendor'):args+=['--include_descriptors_from_image',d/(part+'.img')]
    vb=d/'vos-vbmeta.img'
    run('avbtool','make_vbmeta_image','--key',key,'--algorithm','SHA256_RSA4096','--padding_size','4096','--output',vb,*args)
    assert vb.stat().st_size==4096
    run('avbtool','verify_image','--image',vb,'--key',key)
