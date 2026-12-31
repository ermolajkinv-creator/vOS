"""Android recovery whole-file OTA signature, with a vOS-local signing cert."""
import struct,subprocess,sys,zipfile,shutil,tempfile,os
from pathlib import Path
root=Path(__file__).resolve().parents[1]
def sign(src,out):
    keys=root/'.keys'
    with tempfile.TemporaryDirectory(dir=root/'work') as temp:
        t=Path(temp)
        with open(src,'rb') as f,open(t/'body','wb') as body:
            f.seek(-22,2)
            tail=f.read(22)
            assert tail.startswith(b'PK\x05\x06') and tail[-2:]==b'\0\0'
            f.seek(0)
            shutil.copyfileobj(f,body,1024**2)
            body.truncate(body.tell()-2)
        cert=keys/'ota.x509.pem'
        subprocess.run(['openssl','cms','-sign','-binary','-md','sha256','-noattr','-in',t/'body','-signer',cert,'-inkey',keys/'ota.pem','-outform','DER','-out',t/'sig'],check=True)
        signature=(t/'sig').read_bytes()
        banner=b'signed by SignApk\0'
        comment=len(signature)+6+len(banner)
        footer=struct.pack('<HHH',len(signature)+6,65535,comment)
        assert b'PK\x05\x06' not in (signature+footer)
        subprocess.run(['openssl','cms','-verify','-binary','-inform','DER','-in',t/'sig','-content',t/'body','-out',os.devnull,'-CAfile',cert,'-purpose','any'],check=True)
        with open(t/'body','ab') as b:
            b.write(struct.pack('<H',comment)+banner+signature+footer)
        with zipfile.ZipFile(t/'body') as z:
            assert z.testzip() is None and z.comment==banner+signature+footer
        os.replace(t/'body',out)
if __name__=='__main__':sign(Path(sys.argv[1]),Path(sys.argv[2]))
