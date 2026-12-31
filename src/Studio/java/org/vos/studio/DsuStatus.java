package org.vos.studio;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.os.UserManager;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/** Lineage 24 DynamicSystemClient listener protocol. No hidden API or direct install calls. */
final class DsuStatus implements ServiceConnection {
    static final String PKG="com.android.dynsystem";
    private static final String INSTALL="android.permission.INSTALL_DYNAMIC_SYSTEM";
    private static final ComponentName VERIFY=new ComponentName(PKG,PKG+".VerificationActivity");
    private static final ComponentName SERVICE=new ComponentName(PKG,PKG+".DynamicSystemInstallationService");
    static final int UNKNOWN=0, IDLE=1, INSTALLING=2, READY=3, RUNNING=4;
    private static final int REGISTER=1, UNREGISTER=2, STATUS=3;
    interface Listener {void changed(int state,int cause,long bytes,String note);}

    private final Context app;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Messenger replies=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
    private final Runnable timeout=()->fail("Нет ответа службы DSU");
    private Messenger remote;
    private boolean bound,closed;

    DsuStatus(Context context,Listener listener){
        app=context.getApplicationContext();
        this.listener=listener;
    }
    private static boolean enabled(String property){
        java.lang.Process read=null;
        try{
            read=new ProcessBuilder("/system/bin/getprop",property).start();
            if(!read.waitFor(2,TimeUnit.SECONDS)||read.exitValue()!=0)return false;
            try(BufferedReader br=new BufferedReader(new InputStreamReader(read.getInputStream()))){
                String v=br.readLine();
                return "1".equals(v)||"true".equals(v);
            }
        }catch(Exception unavailable){return false;}
        finally{if(read!=null)read.destroy();}
    }
    // Read only device configuration, on a worker thread. These are prerequisites,
    // not a promise that the bootloader, kernel or vendor will accept a guest.
    private String prerequisites(){
        try{
            UserManager user=app.getSystemService(UserManager.class);
            if(!user.isSystemUser())return "Откройте DSU в основном профиле";
            if(user.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES))
                return "Отладку запретил администратор";
            if(app.checkSelfPermission(INSTALL)!=PackageManager.PERMISSION_GRANTED)
                return "Установка доступна в системной версии vOS";
            PackageManager pm=app.getPackageManager();
            ActivityInfo target=pm.getActivityInfo(VERIFY,0);
            ServiceInfo service=pm.getServiceInfo(SERVICE,0);
            if(pm.checkSignatures("android",PKG)!=PackageManager.SIGNATURE_MATCH||
               (target.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)==0||
               target.applicationInfo.uid!=Process.SYSTEM_UID||service.applicationInfo.uid!=Process.SYSTEM_UID||
               !target.exported||!service.exported||!INSTALL.equals(target.permission)||!INSTALL.equals(service.permission))
                return "Не удалось подтвердить системный установщик";
            if(!enabled("ro.boot.dynamic_partitions")&&!enabled("ro.boot.dynamic_partitions_retrofit")&&
                    !enabled("ro.virtual_ab.enabled"))
                return "Устройство не сообщает о динамических разделах";
        }catch(PackageManager.NameNotFoundException|RuntimeException failure){
            return "Служба DSU недоступна на этом устройстве";
        }
        return null;
    }
    void start(){
        main.postDelayed(timeout,10000);
        new Thread(()->{
            String reason=prerequisites();
            main.post(()->{
                if(closed)return;
                if(reason!=null){fail(reason);return;}
                try{bound=app.bindService(new Intent().setComponent(SERVICE),this,Context.BIND_AUTO_CREATE);}
                catch(RuntimeException denied){bound=false;}
                if(!bound)fail("Android не разрешил подключиться к DSU");
            });
        },"vOS-DSU-status").start();
    }
    private boolean receive(Message m){
        if(closed||!bound||m.what!=STATUS||m.sendingUid!=Process.SYSTEM_UID)return true;
        if(m.arg1<IDLE||m.arg1>RUNNING){fail("Неизвестный статус DSU");return true;}
        main.removeCallbacks(timeout);
        long bytes=0;
        if(m.obj instanceof Bundle)try{
            bytes=((Bundle)m.obj).getLong("KEY_INSTALLED_SIZE",0);
        }catch(RuntimeException ignored){}
        listener.changed(m.arg1,m.arg2,bytes,null);
        return true;
    }
    private void send(int what)throws RemoteException{
        Message message=Message.obtain(null,what);
        message.replyTo=replies;
        remote.send(message);
    }
    @Override public void onServiceConnected(ComponentName name,IBinder binder){
        if(closed)return;
        remote=new Messenger(binder);
        try{send(REGISTER);}catch(RemoteException e){fail("Служба DSU не отвечает");}
    }
    @Override public void onServiceDisconnected(ComponentName name){fail("Отключена служба DSU");}
    @Override public void onBindingDied(ComponentName name){fail("Подключитесь к DSU заново");}
    @Override public void onNullBinding(ComponentName name){fail("Служба DSU не запущена");}
    private void fail(String text){
        if(closed)return;
        close();
        listener.changed(UNKNOWN,0,0,text);
    }
    void close(){
        closed=true;
        main.removeCallbacks(timeout);
        if(remote!=null)try{send(UNREGISTER);}catch(RemoteException ignored){}
        remote=null;
        if(bound)app.unbindService(this);
        bound=false;
    }
    static Intent request(Uri uri,long system,long userdata){
        return new Intent("android.os.image.action.START_INSTALL",uri).setComponent(VERIFY)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra("KEY_SYSTEM_SIZE",system).putExtra("KEY_USERDATA_SIZE",userdata)
            .putExtra("KEY_ONE_SHOT",true).putExtra("KEY_ENABLE_WHEN_COMPLETED",false);
    }
}
