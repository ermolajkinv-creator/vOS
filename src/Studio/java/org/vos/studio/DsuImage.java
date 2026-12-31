package org.vos.studio;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/** Stream one ordinary partition into the single-member gzip expected by DSU.
 * The caller owns both streams and must discard the output on any failure.
 * Structural checks and the content digest do not establish publisher identity. */
final class DsuImage {
    private DsuImage(){}
    interface Progress { void update(long rawBytes) throws IOException; }
    static final class Result {
        final long bytes;
        final String sha256,format;
        Result(long bytes,String sha256,String format){
            this.bytes=bytes;this.sha256=sha256;this.format=format;
        }
    }

    private static final int BUFFER=128*1024, BLOCK=4096, MIN=1024*1024;
    private static final String LIMIT="Распакованный образ превышает доступный размер раздела DSU.";
    private static final String ZIP="В ZIP должен быть только один файл system.img в корне архива.";
    private static final String OTA="Архив обновления OTA не подходит для DSU. Выберите отдельный образ GSI.";

    static Result prepare(InputStream source,OutputStream target,long maxBytes,Progress progress)
            throws IOException {
        if(maxBytes<MIN)throw new IOException(LIMIT);
        if(progress!=null)progress.update(0);
        // Closing the decoders releases native buffers without closing the caller's stream.
        BufferedInputStream in=new BufferedInputStream(new FilterInputStream(source){
            @Override public void close(){}
        },BUFFER);
        byte[] buf=new byte[BUFFER];
        in.mark(8);
        readHeader(in,buf,8);
        in.reset();
        boolean gzip=u16(buf,0)==0x8b1f;
        boolean zip=u16(buf,0)==0x4b50;
        try {
            if(gzip){
                try(GZIPInputStream raw=new GZIPInputStream(in,BUFFER)){
                    return copy(raw,target,buf,maxBytes,progress,"GZIP",null);
                }
            }
            if(zip){
                ZipTail tail=new ZipTail(in);
                try(ZipInputStream raw=new ZipInputStream(tail)){
                    ZipEntry first=raw.getNextEntry();
                    if(first==null)throw new IOException(ZIP);
                    String name=first.getName();
                    if(name.startsWith("META-INF/")||name.equals("payload.bin")||
                            name.equals("payload_properties.txt"))throw new IOException(OTA);
                    if(!name.equals("system.img"))throw new IOException(ZIP);
                    if(first.getSize()>maxBytes)throw new IOException(LIMIT);
                    tail.entry=first;
                    return copy(raw,target,buf,maxBytes,progress,"ZIP",tail);
                }
            }
            return copy(in,target,buf,maxBytes,progress,"IMG",null);
        }catch(ZipException|EOFException e){
            throw new IOException("Архив повреждён или загружен не полностью. Проверьте файл и его CRC.",e);
        }catch(IllegalArgumentException e){
            if(!zip)throw e;
            throw new IOException("Недопустимое имя файла или заголовок ZIP.",e);
        }
    }

    private static void readHeader(InputStream in,byte[] buf,int length)throws IOException{
        int p=0;
        while(p<length){
            int n=in.read(buf,p,length-p);
            if(n<=0)break;
            p+=n;
        }
        if(p>=4)rejectContainer(buf,p);
        if(p<length)throw new IOException("Файл слишком короткий. Нужен полный образ GSI.");
    }
    private static int u16(byte[] b,int i){return (b[i]&255)|((b[i+1]&255)<<8);}
    private static long u32(byte[] b,int i){return u16(b,i)|((long)u16(b,i+2)<<16);}
    private static void rejectContainer(byte[] b,int length)throws IOException{
        long magic=u32(b,0);
        if(magic==0xed26ff3aL)
            throw new IOException("Образ Android sparse не поддерживается. Сначала преобразуйте его в обычный IMG.");
        if(length>=6&&magic==0x587a37fdL&&u16(b,4)==0x005a)
            throw new IOException("Формат XZ не поддерживается. Сначала распакуйте архив и выберите файл .img.");
        if(magic==0x55417243L)throw new IOException(OTA); // CrAU
    }

    private static final class FastGzip extends GZIPOutputStream {
        FastGzip(OutputStream out)throws IOException{
            super(out,BUFFER);
            def.setLevel(Deflater.BEST_SPEED);
        }
        // finish() is explicit and happens only after input validation.
        @Override public void close(){def.end();}
    }

    private static Result copy(InputStream raw,OutputStream target,byte[] buf,long max,
                               Progress progress,String container,ZipTail tail)throws IOException{
        readHeader(raw,buf,BLOCK);
        final int sb=1024;
        String fs;
        long blocks,shift;
        if(u32(buf,sb)==0xe0f5e1e2L){
            fs="EROFS";shift=buf[sb+12]&255;blocks=u32(buf,sb+36);
            if((u32(buf,sb+80)&0x80)!=0)blocks|=(long)u16(buf,sb+14)<<32;
        }else if(u32(buf,sb)==0xf2f52010L){
            fs="F2FS";shift=u32(buf,sb+16);blocks=u32(buf,sb+36)|(u32(buf,sb+40)<<32);
        }else if(u16(buf,sb+56)==0xef53){
            fs="ext4";shift=10+u32(buf,sb+24);blocks=u32(buf,sb+4);
            if((u32(buf,sb+96)&0x80)!=0)blocks|=u32(buf,sb+336)<<32;
        }else throw new IOException("Не найден образ ext4, EROFS или F2FS. Выберите несжатый IMG, GZIP или ZIP с system.img.");
        if(shift<9||shift>16||blocks<=0)throw new IOException("Некорректный заголовок файловой системы "+fs+".");
        if(blocks>(max>>shift))throw new IOException(LIMIT);
        long expected=blocks<<shift;
        MessageDigest hash;
        try{hash=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 недоступен.",e);}
        long count=0;
        try(FastGzip out=new FastGzip(target)){
            int n=BLOCK;
            while(n!=-1){
                if(n==0)throw new IOException("Не удалось прочитать данные образа.");
                if(n>max-count)throw new IOException(LIMIT);
                out.write(buf,0,n);
                hash.update(buf,0,n);
                count+=n;
                if(progress!=null)progress.update(count);
                n=raw.read(buf,0,(int)Math.min(buf.length-1,max-count)+1);
            }
            if(count<MIN||count<expected)throw new IOException("Образ слишком мал или обрезан. Загрузите полный IMG.");
            if(count%BLOCK!=0)throw new IOException("Размер образа должен быть кратен 4096 байтам.");
            if(tail!=null)tail.validate((ZipInputStream)raw,buf);
            out.finish();
            out.flush();
        }
        StringBuilder hex=new StringBuilder(64);
        for(byte b:hash.digest())hex.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));
        return new Result(count,hex.toString(),fs+" · "+container);
    }

    /** ZipInputStream validates the payload CRC but tolerates a missing central
     * directory. Retain only the final records, including maximum ZIP comments,
     * so a truncated archive or a different central filename cannot pass. */
    private static final class ZipTail extends FilterInputStream {
        private final byte[] ring=new byte[256*1024];
        private static final long U32=0xffffffffL;
        private long end;
        private ZipEntry entry;
        ZipTail(InputStream in){super(in);}
        @Override public int read()throws IOException{
            int b=in.read();
            if(b>=0)ring[index(end++)]=(byte)b;
            return b;
        }
        @Override public int read(byte[] b,int off,int len)throws IOException{
            int n=in.read(b,off,Math.min(len,ring.length));
            if(n>0){
                int p=index(end),first=Math.min(n,ring.length-p);
                System.arraycopy(b,off,ring,p,first);
                if(first<n)System.arraycopy(b,off+first,ring,0,n-first);
                end+=n;
            }
            return n;
        }
        private int index(long i){return (int)i&(ring.length-1);}
        private long number(long p,int bytes)throws IOException{
            if(p<0||p<end-ring.length||p>end-bytes)throw new IOException(ZIP);
            long value=0;
            for(int i=bytes-1;i>=0;i--)value=(value<<8)|(ring[index(p+i)]&255L);
            return value;
        }
        void validate(ZipInputStream zip,byte[] buf)throws IOException{
            if(zip.getNextEntry()!=null)throw new IOException(ZIP);
            long before=end;
            int n;
            while((n=read(buf))!=-1)if(n==0||end-before>ring.length)throw new IOException(ZIP);
            long e=end-22;
            while(e>=0&&e>=end-65557&&(number(e,4)!=0x06054b50L||number(e+20,2)!=end-e-22))e--;
            if(e<0||e<end-65557||number(e+4,4)!=0||number(e+8,2)!=1||number(e+10,2)!=1)
                throw new IOException("Повреждён или неполон каталог ZIP. "+ZIP);
            long dir=number(e+16,4),len=number(e+12,4),limit=e;
            if(e>=20&&number(e-20,4)==0x07064b50L){ // ZIP64
                limit=number(e-12,8);
                if(number(limit,4)!=0x06064b50L||number(limit+24,8)!=1||number(limit+32,8)!=1)
                    throw new IOException(ZIP);
                dir=number(limit+48,8);len=number(limit+40,8);
            }
            if(dir<0||len<56||dir!=limit-len||number(dir,4)!=0x02014b50L||
                    number(dir+28,2)!=10||56+number(dir+30,2)+number(dir+32,2)!=len||
                    number(dir+42,4)!=0||number(dir+10,2)!=entry.getMethod()||
                    number(dir+16,4)!=entry.getCrc()||
                    number(dir+20,4)!=Math.min(U32,entry.getCompressedSize())||
                    number(dir+24,4)!=Math.min(U32,entry.getSize()))throw new IOException(ZIP);
            for(int i=0;i<10;i++)if(number(dir+46+i,1)!="system.img".charAt(i))throw new IOException(ZIP);
        }
    }
}
