package org.vos.studio;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Java 8. Optionally pass an actual raw GSI and its expected SHA-256. */
public final class DsuImageTest {
    private static final int SIZE=1024*1024;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    private static byte[] image(String type){
        byte[] raw=new byte[SIZE];
        ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        if(type.equals("ext4")){
            b.putShort(1080,(short)0xef53).putInt(1048,2).putInt(1028,SIZE/4096);
        }else if(type.equals("EROFS")){
            b.putInt(1024,0xe0f5e1e2).put(1036,(byte)12).putInt(1060,SIZE/4096);
        }else{
            b.putInt(1024,0xf2f52010).putInt(1040,12).putLong(1060,SIZE/4096);
        }
        return raw;
    }

    private static byte[] gzip(byte[] raw)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(GZIPOutputStream gz=new GZIPOutputStream(buf)){gz.write(raw);}
        return buf.toByteArray();
    }

    private static byte[] zip(byte[] raw,boolean stored,String... names)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(buf)){
            for(String name:names){
                ZipEntry entry=new ZipEntry(name);
                if(stored){
                    CRC32 crc=new CRC32();crc.update(raw);
                    entry.setMethod(ZipEntry.STORED);entry.setSize(raw.length);entry.setCrc(crc.getValue());
                }
                zip.putNextEntry(entry);zip.write(raw);zip.closeEntry();
            }
            zip.setComment("Тема vOS");
        }
        return buf.toByteArray();
    }

    private static void good(byte[] src,byte[] raw,String format)throws Exception{
        ByteArrayInputStream in=new ByteArrayInputStream(src){
            @Override public int read(byte[] b,int off,int len){return super.read(b,off,Math.min(177,len));}
            @Override public void close(){throw new AssertionError("closed source");}
        };
        ByteArrayOutputStream out=new ByteArrayOutputStream(){
            @Override public void close(){throw new AssertionError("closed target");}
        };
        long[] last={-1};
        DsuImage.Result result=DsuImage.prepare(in,out,raw.length,n->{
            check(n>last[0]&&n<=raw.length,"progress");last[0]=n;
        });
        check(result.format.equals(format),"format "+result.format);
        check(result.bytes==raw.length&&last[0]==raw.length,"raw length");
        StringBuilder hex=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(raw))hex.append(String.format("%02x",b&255));
        check(hex.toString().equals(result.sha256),"raw hash");
        try(GZIPInputStream gzip=new GZIPInputStream(new ByteArrayInputStream(out.toByteArray()))){
            byte[] copy=new byte[raw.length];
            for(int p=0;p<copy.length;){
                int n=gzip.read(copy,p,copy.length-p);check(n>0,"short output");p+=n;
            }
            check(gzip.read()==-1&&Arrays.equals(copy,raw),"output mismatch");
        }
    }

    private static void bad(byte[] bytes,String message)throws Exception{
        try{
            DsuImage.prepare(new ByteArrayInputStream(bytes),new ByteArrayOutputStream(),SIZE*2L,null);
        }catch(IOException expected){
            check(expected.getMessage().contains(message),"expected "+message+", got "+expected);
            return;
        }
        throw new AssertionError("accepted "+message);
    }

    private static void tests()throws Exception{
        byte[] raw=image("ext4");
        // Exercise the sliding ZIP tail several times with incompressible data.
        byte[] noise=new byte[SIZE-4096];new Random(2525).nextBytes(noise);
        System.arraycopy(noise,0,raw,4096,noise.length);
        good(raw,raw,"ext4 · IMG");
        byte[] gz=gzip(raw);
        good(gz,raw,"ext4 · GZIP");
        byte[] archive=zip(raw,false,"system.img");
        good(archive,raw,"ext4 · ZIP");
        byte[] erofs=image("EROFS");
        good(zip(erofs,true,"system.img"),erofs,"EROFS · ZIP");
        byte[] f2fs=image("F2FS");
        good(gzip(f2fs),f2fs,"F2FS · GZIP");
        byte[] padded=Arrays.copyOf(raw,SIZE+4096);
        good(padded,padded,"ext4 · IMG");
        bad(new byte[0],"короткий");
        bad(new byte[SIZE],"ext4");
        bad(Arrays.copyOf(raw,SIZE-4096),"обрезан");
        bad(Arrays.copyOf(raw,SIZE+1),"4096");
        bad(new byte[]{(byte)0xfd,'7','z','X','Z',0},"XZ");
        bad(new byte[]{'C','r','A','U'},"OTA");
        byte[] sparse=new byte[28];
        sparse[0]=0x3a;sparse[1]=(byte)0xff;sparse[2]=0x26;sparse[3]=(byte)0xed;
        bad(sparse,"sparse");bad(gzip(sparse),"sparse");bad(zip(sparse,false,"system.img"),"sparse");
        bad(Arrays.copyOf(gz,gz.length-1),"CRC");
        gz[gz.length-8]^=1;bad(gz,"CRC");
        bad(zip(erofs,false,"payload.bin"),"OTA");
        bad(zip(erofs,false,"META-INF/com/android/metadata"),"OTA");
        bad(zip(erofs,false,"system.img","vendor.img"),"system.img");
        for(String name:new String[]{"../system.img","/system.img","path/system.img","system.img/","super.img"})
            bad(zip(erofs,false,name),"system.img");
        bad(Arrays.copyOf(archive,archive.length-2),"ZIP");
        int end=archive.length-22-"Тема vOS".getBytes("UTF-8").length;
        int dir=ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN).getInt(end+16);
        archive[dir+46]^=1; // central filename disagrees with local header
        bad(archive,"ZIP");
        byte[] stored=zip(raw,true,"system.img");
        stored[20000]^=1;bad(stored,"CRC");
        try{
            DsuImage.prepare(new ByteArrayInputStream(gzip(padded)),new ByteArrayOutputStream(),SIZE,n->{
                check(n<=SIZE,"limit exceeded");
            });
            throw new AssertionError("accepted oversized gzip");
        }catch(IOException expected){check(expected.getMessage().contains("размер"),"limit");}
        IOException stop=new IOException("cancelled");
        try{
            DsuImage.prepare(new ByteArrayInputStream(raw),new ByteArrayOutputStream(),SIZE,n->{
                if(n>=4096)throw stop;
            });
            throw new AssertionError("ignored cancellation");
        }catch(IOException expected){check(expected==stop,"cancellation lost");}
        System.out.println("DsuImage OK (IMG/GZIP/ZIP, limits, CRC, paths, cancellation)");
    }

    public static void main(String[] args)throws Exception{
        tests();
        if(args.length==0)return;
        File file=new File(args[0]);
        try(FileInputStream in=new FileInputStream(file)){
            OutputStream sink=new OutputStream(){
                @Override public void write(int value){}
                @Override public void write(byte[] b,int offset,int length){}
            };
            DsuImage.Result r=DsuImage.prepare(in,sink,file.length(),null);
            check(r.bytes==file.length(),"actual image length");
            if(args.length>1)check(r.sha256.equals(args[1]),"actual image digest");
            System.out.println(r.format+" "+r.bytes+" "+r.sha256);
        }
    }
}
