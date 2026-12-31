"""Install vOS into a disposable ext4 image. Never operates on a block device."""
from pathlib import Path
import tempfile, hashlib, subprocess, os, sys, re, json, stat, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
def run(*a,**kw):
    return subprocess.run(list(map(str,a)),check=True,**kw)
def verify(image):
    run('e2fsck','-f','-n',image)
class Ext4:
    def __init__(self,img):
        self.img=Path(img).resolve(strict=True)
        assert self.img.is_relative_to(root/'work') and self.img.is_file() and self.img.name.endswith('.img')
        self.folder=Path(tempfile.mkdtemp(dir=self.img.parent))
        self.writes=[];self.removals=[]
        self.entries={}
    def call(self,op,writing=False):
        if writing:
            p=run('debugfs','-w','-f','-',self.img,input=op.encode(),capture_output=True)
            err='\n'.join(p.stderr.decode().splitlines()[1:])
            if err:raise ValueError((op,err))
        else:
            p=run('debugfs','-R',op,self.img,capture_output=True)
        return p.stdout
    def info(self,path):
        return self.call('stat '+path).decode()
    def ls(self,path):
        files={}
        for line in self.call('ls -p '+path).decode().splitlines():
            if line.startswith('/'):
                fields=line.split('/')
                if fields[1]!='0' and fields[5] not in ('','.','..'):files[fields[5]]=fields[2]
        return files
    def exists(self,path):
        return 'Inode: ' in self.info(path)
    def read(self,path):
        assert self.exists(path),path
        return self.call('cat '+path)
    def rm(self,path):
        assert re.fullmatch('/[a-zA-Z0-9._+/=@~-]+',path),path
        if 'Type: directory' in self.info(path):
            for entry in self.ls(path):self.rm(path+'/'+entry)
            self.call('rmdir '+path+'\n',True)
        else:self.call('rm '+path+'\n',True)
    def write(self,path,data,mode=None,context=None):
        assert re.fullmatch('/[a-zA-Z0-9._+/=@~-]+',path),path
        directory=data is None
        parent=path.rsplit('/',1)[0] or '/'
        if not self.exists(parent):self.write(parent,None)
        if directory and self.exists(path):return
        old=self.info(path)
        # Keep the existing file's mode and SELinux label on replacement.
        original=re.search('Mode: +([0-7]+)',old)
        label=re.search('security.selinux .*?= "([^"]+)"',old)
        if not label and not context:label=re.search('security.selinux .*?= "([^"]+)"',self.info(parent))
        context=context or (label[1].split('\\')[0] if label else 'u:object_r:system_file:s0')
        cfile=self.folder/'context';cfile.write_bytes(context.encode()+b'\0')
        mode=mode or (original[1] if original else ('0755' if directory else '0644'))
        if directory:op='mkdir '+path
        else:
            buf=self.folder/'file'
            if isinstance(data,Path):data=data.read_bytes()
            buf.write_bytes(data)
            op=('rm '+path+'\n' if original else '')+f'write {buf} {path}'
        bits=0o40000 if directory else 0o100000
        self.call(f'{op}\nset_inode_field {path} mode 0{bits+int(mode,8):o}\nset_inode_field {path} uid 0\nset_inode_field {path} gid 0\nea_set -f {cfile} {path} security.selinux\n',True)
        assert 'security.selinux' in self.info(path),path
        if not directory:
            assert self.read(path)==data,path
            self.entries[path]=hashlib.sha256(data).hexdigest()
    def install(self,product):
        for apk,folder in [('Home','app/vOSHome'),('Studio','priv-app/vOSStudio'),('Shell','overlay'),('Framework','overlay')]:
            file='vOS'+apk+'.apk'
            self.write(f'{product}/{folder}/{file}',root/'work'/file)
        self.write(f'{product}/etc/permissions/privapp-permissions-vOS.xml',root/'src/privapp-permissions-vOS.xml')
        # OverlayConfig overrides isStatic on partitions with a config file.
        config=f'{product}/overlay/config/config.xml'
        if self.exists(config):
            doc=ET.fromstring(self.read(config))
            for package in ('org.vos.overlay.shell','org.vos.overlay.framework'):
                doc.insert(0,ET.Element('overlay',package=package,enabled='true',mutable='false'))
            self.write(config,ET.tostring(doc,encoding='utf-8',xml_declaration=True))
        self.write(f'{product}/media/bootanimation.zip',root/'work/bootanimation.zip')
        dark=f'{product}/media/bootanimation-dark.zip'
        if self.exists(dark):self.write(dark,root/'work/bootanimation.zip')
        # Keep Trebuchet for quickstep. vOS Home is the preferred initial handler.
        self.write(f'{product}/etc/preferred-apps/vos-home.xml',root/'src/vos-home.xml')
        for prop in (product+'/etc/build.prop',product+'/build.prop'):
            if 'Type: regular' in self.info(prop):
                contents=self.read(prop).rstrip()+b'\n\n# vOS\nro.product.vos.version=1.0\nro.product.vos.platform=24.0\n'
                contents=re.sub(rb'^ro.lineage.display.version=.*',b'ro.lineage.display.version=vOS 1.0 / LineageOS 24.0',contents,flags=re.M)
                self.write(prop,contents)
                break
    def trim(self,partitions):
        # No OTA from the parent ROM should be installed over a vOS build.
        optional={'Updater','LineageUpdater','AudioFX','BasicDreams','PhotoTable','LiveWallpapers','MagicSmokeWallpapers','VisualizationWallpapers','EasterEgg','PartnerBookmarksProvider','Traceur'}
        for part in partitions:
            for folder in ('app','priv-app'):
                parent=f'{part}/{folder}'
                for entry in sorted(optional.intersection(self.ls(parent))):
                    name=parent+'/'+entry; self.rm(name); self.removals.append(name)
    def report(self,device):
        manifest={'files':self.entries,'removed':self.removals}
        print(json.dumps(manifest,indent=2))
        (root/'work'/device/'components.json').write_text(json.dumps(manifest,indent=2)+'\n')
        import shutil
        shutil.rmtree(self.folder)
