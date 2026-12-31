package org.vos.studio;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.UUID;

/** A single read-only handoff. No external path is ever passed to the filesystem. */
public final class DsuProvider extends ContentProvider {
    static final String AUTHORITY="org.vos.studio.dsu";
    static final int READ=Intent.FLAG_GRANT_READ_URI_PERMISSION;
    static final long WINDOW=15*60*1000L;
    static File blob(Context c){return new File(c.getCacheDir(),"guest-system.gz");}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("guest",0);}
    static synchronized Uri authorize(Context c){
        if(!blob(c).isFile())throw new IllegalStateException("Нет файла");
        revoke(c);
        Uri uri=new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath(UUID.randomUUID().toString()).appendPath("system.gz").build();
        prefs(c).edit().putString("uri",uri.toString())
                .putLong("expires",System.currentTimeMillis()+WINDOW).apply();
        // VerificationActivity starts a separate service after the PIN screen.
        c.grantUriPermission(DsuStatus.PKG,uri,READ);
        return uri;
    }
    static synchronized void revoke(Context c){
        String previous=prefs(c).getString("uri",null);
        if(previous==null)return;
        prefs(c).edit().remove("uri").remove("expires").apply();
        c.revokeUriPermission(Uri.parse(previous),READ);
    }
    static synchronized void discard(Context c){
        revoke(c);
        prefs(c).edit().clear().apply();
        blob(c).delete();
    }
    @Override public boolean onCreate(){return true;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(Binder.getCallingUid()!=Process.SYSTEM_UID||!"r".equals(mode))
            throw new FileNotFoundException();
        long identity=Binder.clearCallingIdentity();
        try{
            Context c=getContext();
            synchronized(DsuProvider.class){
                SharedPreferences p=prefs(c);
                long remaining=p.getLong("expires",0)-System.currentTimeMillis();
                if(remaining<=0||remaining>WINDOW||!uri.toString().equals(p.getString("uri",null)))
                    throw new FileNotFoundException();
                ParcelFileDescriptor result=ParcelFileDescriptor.open(blob(c),ParcelFileDescriptor.MODE_READ_ONLY);
                // The system now owns an open descriptor. Unlink the temporary
                // copy so it is freed even when installation is cancelled.
                discard(c);
                return result;
            }
        }finally{Binder.restoreCallingIdentity(identity);}
    }
    @Override public String getType(Uri uri){return "application/gzip";}
    @Override public Cursor query(Uri uri,String[] fields,String filter,String[] args,String order){return null;}
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String filter,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String filter,String[] args){throw new UnsupportedOperationException();}
}
