package org.vos.studio;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.os.CancellationSignal;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Preparation stays off the main thread. A stopped activity is never retained. */
final class DsuJob {
    static final long GIB=1L<<30;
    private static final long MIB=1L<<20;
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static DsuJob session;
    static DsuJob get(Context c){
        if(session==null)session=new DsuJob(c.getApplicationContext());
        return session;
    }
    private final Context app;
    private final File temporary;
    Runnable listener;
    boolean busy;
    volatile boolean cancelled;
    private CancellationSignal signal;
    private volatile AssetFileDescriptor active;
    String name="",error;
    long progress;
    private long last;
    DsuImage.Result image;
    private DsuJob(Context c){
        app=c;
        temporary=new File(app.getCacheDir(),"guest-system.part");
        temporary.delete();
        refresh();
    }
    void refresh(){
        if(busy)return;
        synchronized(DsuProvider.class){
            SharedPreferences p=DsuProvider.prefs(app);
            File file=DsuProvider.blob(app);
            String hash=p.getString("hash","");
            if(!file.isFile()||file.length()!=p.getLong("size",-1)||p.getLong("raw",0)<=0||
                    !hash.matches("[a-f0-9]{64}")||System.currentTimeMillis()-file.lastModified()>24*3600000L){
                DsuProvider.discard(app);
                image=null;name="";
                return;
            }
            name=p.getString("name","");
            image=new DsuImage.Result(p.getLong("raw",0),hash,p.getString("format",""));
        }
    }
    void clear(){
        if(busy){
            if(cancelled)return;
            cancelled=true;
            CancellationSignal cancel=signal;
            AssetFileDescriptor opened=active;
            new Thread(()->{
                cancel.cancel();
                if(opened!=null)try{opened.close();}catch(IOException ignored){}
            },"vOS-DSU-cancel").start();
            return;
        }
        DsuProvider.discard(app);image=null;name="";error=null;
    }
    long free(){return app.getCacheDir().getUsableSpace();}
    private void update(){if(listener!=null)listener.run();}
    void start(Uri uri){
        if(busy||image!=null)return;
        if(!"content".equals(uri.getScheme())||DsuProvider.AUTHORITY.equals(uri.getAuthority())){
            error="Откройте образ через системный выбор файлов";update();return;
        }
        signal=new CancellationSignal();
        progress=last=0;cancelled=false;busy=true;name="Образ GSI";error=null;
        update();
        WORKER.execute(()->prepare(uri));
    }
    private String label(Uri uri){
        try(Cursor row=app.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null,signal)){
            if(row!=null&&row.moveToFirst()&&!row.isNull(0)){
                String s=row.getString(0).replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
                if(!s.isEmpty())return s.substring(0,Math.min(s.length(),120));
            }
        }catch(RuntimeException ignored){}
        return "system.img";
    }
    private void part(long bytes)throws IOException{
        if(cancelled)throw new InterruptedIOException();
        long now=SystemClock.uptimeMillis();
        if(now-last<200)return;
        if(free()<512*MIB)throw new IOException("Недостаточно места для временного файла");
        last=now;
        MAIN.post(()->{progress=bytes;update();});
    }
    private void prepare(Uri uri){
        try{
            String fileName=label(uri);
            MAIN.post(()->{name=fileName;update();});
            DsuImage.Result result;
            signal.throwIfCanceled();
            try(AssetFileDescriptor opened=app.getContentResolver().openAssetFileDescriptor(uri,"r",signal)){
                if(opened==null)throw new IOException("Не удалось открыть образ");
                active=opened;
                signal.throwIfCanceled();
                try(InputStream in=opened.createInputStream();
                    BufferedOutputStream out=new BufferedOutputStream(new FileOutputStream(temporary),128*1024)){
                    result=DsuImage.prepare(in,out,Math.min(32*GIB,free()-512*MIB),this::part);
                }
            }finally{active=null;}
            if(cancelled)throw new InterruptedIOException();
            if(!temporary.renameTo(DsuProvider.blob(app)))throw new IOException("Не удалось подготовить копию GSI");
            DsuProvider.prefs(app).edit().putString("name",fileName)
                .putLong("size",DsuProvider.blob(app).length()).putLong("raw",result.bytes)
                .putString("format",result.format).putString("hash",result.sha256).apply();
            MAIN.post(()->{
                busy=false;
                if(cancelled)clear();else image=result;
                update();
            });
        }catch(IOException|RuntimeException failure){
            temporary.delete();
            String message=failure.getMessage();
            String reason=message!=null&&message.matches("(?s)^[А-ЯЁ].{1,160}$")?message:
                "Не удалось прочитать образ. Проверьте файл и свободное место.";
            MAIN.post(()->{busy=false;name="";error=cancelled?null:reason;update();});
        }
    }
}
