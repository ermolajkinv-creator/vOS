package org.vos.studio;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.EditText;
import android.content.res.ColorStateList;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.Locale;

/** Explicit user selection and confirmation only. Never accepts an image from the launch Intent. */
public final class DsuActivity extends GlassActivity {
    private static final int PICK=26;
    private static final int[] SIZES={2,4,8,16};
    private static final long GIB=DsuJob.GIB, MIB=1L<<20;
    private static final int MINT=0xffa5f2d4, SKY=0xffbadfff;
    private final TextView[] chips=new TextView[SIZES.length];
    private TextView status,detail,file,meta,summary,primary,remove,digest,explain;
    private LinearLayout thumb;
    private ProgressBar spinner,storage;
    private DsuJob job;
    private DsuStatus monitor;
    private int state,userdata=4;
    private boolean started,confirming,recheck;
    private String reason,feedback;
    private final Runnable resumeCheck=()->{
        if(started&&pending()){recheck=true;connect();}
    };
    private boolean pending(){return DsuProvider.prefs(this).contains("uri");}

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        job=DsuJob.get(this);
        if(saved!=null)for(int n:SIZES)if(saved.getInt("data")==n)userdata=n;
        LinearLayout top=row();
        ImageView arrow=new ImageView(this);
        arrow.setImageResource(R.drawable.ic_dsu);arrow.setPadding(dp(9),dp(9),dp(9),dp(9));
        arrow.setBackground(shape(0x24ffffff,18));
        top.addView(arrow,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout title=column();
        add(title,txt("DSU Sideloader",26,660,white),-2,0);
        add(title,txt("Пробный запуск Android",14,440,soft),-2,3);
        flex(top,title,-2,13);
        add(page,top,-2,7);

        thumb=card(22);
        file=txt("",20,600,white);
        file.setMaxLines(2);file.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        add(thumb,file,-2,0);
        meta=txt("",14,440,soft);add(thumb,meta,-2,7);
        spinner=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        spinner.setIndeterminate(true);
        add(thumb,spinner,5,12);
        digest=txt("",13,520,SKY);digest.setTypeface(Typeface.MONOSPACE);
        digest.setGravity(Gravity.CENTER_VERTICAL);digest.setPadding(0,dp(9),0,dp(9));
        action(digest,this::compare);
        digest.setAccessibilityDelegate(new ButtonRole());
        add(thumb,digest,48,4);
        primary=txt("",16,630,0xff0a253c);
        primary.setGravity(Gravity.CENTER);
        primary.setBackground(shape(0xffc7e7ff,27));
        primary.setFilterTouchesWhenObscured(true);
        primary.setAccessibilityDelegate(new ButtonRole());
        action(primary,this::proceed);
        add(thumb,primary,52,16);
        remove=txt("",15,550,white);remove.setGravity(Gravity.CENTER);
        action(remove,()->{job.clear();feedback=null;render();});
        add(thumb,remove,46,5);

        LinearLayout space=card(14);
        add(space,txt("Данные гостевой системы",18,610,white),-2,0);
        LinearLayout choices=row();add(space,choices,48,16);
        for(int i=0;i<SIZES.length;i++){
            int n=SIZES[i];
            TextView t=chips[i]=txt(n+" ГБ",14,570,white);
            t.setGravity(Gravity.CENTER);
            t.setAccessibilityDelegate(new ButtonRole());
            action(t,()->{userdata=n;render();});
            flex(choices,t,48,i==0?0:6);
        }
        storage=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        storage.setMax(1000);
        add(space,storage,7,15);
        summary=txt("",14,450,soft);add(space,summary,-2,8);

        LinearLayout service=card(14);
        LinearLayout line=row();
        status=txt("",17,620,MINT);flex(line,status,-2,0);
        TextView refresh=txt("Обновить",14,560,SKY);
        refresh.setPadding(dp(9),0,0,0);refresh.setGravity(Gravity.CENTER);
        action(refresh,()->{if(!confirming&&!pending())connect();});
        line.addView(refresh,new LinearLayout.LayoutParams(-2,dp(44)));
        add(service,line,-2,-4);
        detail=txt("",14,440,soft);add(service,detail,-2,2);
        explain=txt("",14,410,soft);explain.setPadding(dp(8),0,dp(8),dp(4));
        add(page,explain,-2,16);
    }
    private void compare(){
        if(job.image==null)return;
        String hash=job.image.sha256;
        LinearLayout form=column();
        form.setPadding(dp(22),dp(10),dp(22),0);
        TextView value=txt(hash,14,500,SKY);value.setTypeface(Typeface.MONOSPACE);
        value.setTextIsSelectable(true);
        add(form,value,-2,0);
        EditText expected=new EditText(this);
        expected.setHint("SHA-256 файла IMG от издателя");expected.setTextSize(15);
        expected.setSingleLine(true);expected.setSelectAllOnFocus(true);
        expected.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});
        add(form,expected,-2,14);
        TextView result=txt("Сравните с суммой распакованного образа.",14,450,soft);
        add(form,result,-2,10);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Проверка SHA-256").setView(form)
                .setNegativeButton("Закрыть",null).setNeutralButton("Копировать",null)
                .setPositiveButton("Сверить",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("SHA-256",hash));
            toast("SHA-256 скопирован");
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String entered=expected.getText().toString().trim();
            boolean same=hash.equalsIgnoreCase(entered);
            result.setTextColor(same?MINT:0xffffb69c);
            result.setText(same?"Суммы совпадают":entered.matches("[a-fA-F0-9]{64}")?
                    "Суммы различаются. Не устанавливайте этот файл.":"Введите 64 шестнадцатеричных символа");
        });
    }
    private LinearLayout card(int gap){
        LinearLayout v=column();
        v.setPadding(dp(18),dp(17),dp(18),dp(17));
        lens(v,28,0);
        add(page,v,-2,gap);
        return v;
    }
    private static final class ButtonRole extends View.AccessibilityDelegate{
        @Override public void onInitializeAccessibilityNodeInfo(View v,android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(v,info);
            info.setClassName("android.widget.Button");
        }
    }
    private static String size(long bytes){
        return bytes>=GIB?String.format(Locale.forLanguageTag("ru"),"%.1f ГБ",bytes/(double)GIB):
                Math.max(0,bytes/MIB)+" МБ";
    }
    private long required(){return (userdata+1L)*GIB+(job.image==null?0:job.image.bytes);}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("data",userdata);}
    @Override protected void onStart(){
        super.onStart();started=true;
        job.listener=this::render;
        job.refresh();
        recheck=false;
        connect();
        if(pending())page.postDelayed(resumeCheck,4000);
    }
    @Override protected void onStop(){
        started=false;confirming=false;
        // The PIN screen can stop this activity. Remain subscribed to the
        // one-shot cancellation event until we return or are destroyed.
        if(monitor!=null&&!pending())monitor.close();
        page.removeCallbacks(resumeCheck);
        job.listener=null;
        if(isFinishing()&&job.busy)job.clear();
        super.onStop();
    }
    @Override protected void onDestroy(){
        if(monitor!=null)monitor.close();
        super.onDestroy();
    }
    private void connect(){
        if(monitor!=null)monitor.close();
        page.removeCallbacks(resumeCheck);
        state=DsuStatus.UNKNOWN;reason=null;
        render();
        monitor=new DsuStatus(this,this::changed);
        monitor.start();
    }
    private void changed(int next,int cause,long bytes,String note){
        state=next;reason=note;
        if(state==DsuStatus.INSTALLING||state==DsuStatus.READY||state==DsuStatus.RUNNING){
            if(!job.busy)job.refresh();
            feedback=state==DsuStatus.INSTALLING&&bytes>0?"Записано в текущий раздел: "+size(bytes):null;
        }else if(cause>=2){
            DsuProvider.revoke(this);
            feedback=cause==2?"Установка отменена":cause==3?"Ошибка чтения или записи. Проверьте свободное место.":
                    cause==4?"Android отклонил источник GSI":"Android отклонил установку. Проверьте совместимость образа.";
            if(!job.busy)job.refresh();
        }
        if(recheck&&state==DsuStatus.IDLE&&cause==0&&pending()){
            DsuProvider.revoke(this);
            feedback="Установка не началась. Можно повторить запрос.";
        }
        recheck=false;
        if(!started&&!pending()&&monitor!=null)monitor.close();
        if(confirming){
            confirming=false;
            if(state==DsuStatus.IDLE&&cause==0&&started)send();
        }
        render();
    }
    private void render(){
        if(!started)return;
        long free=job.free();
        boolean prepared=job.image!=null;
        boolean occupied=state==DsuStatus.INSTALLING||state==DsuStatus.READY||state==DsuStatus.RUNNING;
        boolean waiting=pending();
        boolean canStart=prepared&&state==DsuStatus.IDLE&&free>=required()&&!confirming&&!waiting;
        file.setText(prepared||job.busy?job.name:"Образ системы");
        meta.setTextColor(job.error!=null?0xffffc5ae:soft);
        meta.setText(job.error!=null?job.error:job.busy?"Подготовка GSI  ·  "+size(job.progress):
                prepared?job.image.format+"  ·  "+size(job.image.bytes):"IMG, IMG.GZ или ZIP с одним system.img");
        spinner.setVisibility(job.busy||confirming||waiting?View.VISIBLE:View.GONE);
        digest.setVisibility(prepared?View.VISIBLE:View.GONE);
        if(prepared){
            String sha=job.image.sha256;
            digest.setText("SHA-256  "+sha.substring(0,8)+"…"+sha.substring(sha.length()-6)+"  ›");
            digest.setContentDescription("Сверить SHA-256");
        }
        primary.setText(job.busy?(job.cancelled?"Отмена…":"Отменить подготовку"):
                !prepared?"Выбрать GSI":confirming?"Проверка DSU…":
                occupied?"DSU уже используется":waiting?"Ожидание Android…":state!=DsuStatus.IDLE?"Установка недоступна":
                free<required()?"Недостаточно места":"Установить через DSU");
        boolean active=job.busy?!job.cancelled:!prepared?!occupied&&!confirming:canStart;
        primary.setEnabled(active);primary.setAlpha(active?1f:.54f);
        remove.setText(job.error!=null?"Закрыть сообщение":"Убрать временную копию");
        remove.setVisibility((prepared||job.error!=null)&&!confirming&&!occupied?View.VISIBLE:View.GONE);
        for(int i=0;i<SIZES.length;i++){
            TextView t=chips[i];boolean chosen=SIZES[i]==userdata;
            t.setSelected(chosen);t.setEnabled(!confirming&&!occupied);
            t.setAlpha(occupied?.5f:1f);
            t.setTextColor(chosen?0xff112940:white);
            t.setBackground(shape(chosen?0xffd0e9ff:0x25ffffff,17));
        }
        long estimate=prepared?required():userdata*GIB;
        storage.setProgressTintList(ColorStateList.valueOf(estimate>free?0xffffba92:SKY));
        storage.setProgress((int)Math.min(1000,Math.round(1000d*estimate/Math.max(1,free))));
        summary.setTextColor(estimate>free?0xffffceab:soft);
        summary.setText("Свободно "+size(free)+(prepared?"  ·  Нужно ≈ "+size(required()):"  ·  Для данных "+userdata+" ГБ")+
                (estimate>free?"\nНе хватает "+size(estimate-free):""));
        status.setTextColor(reason==null?MINT:0xffffd6a5);
        switch(state){
            case DsuStatus.IDLE:
                status.setText("Служба DSU готова");
                detail.setText(feedback==null?"После установки выберите перезапуск в системном уведомлении.":feedback);break;
            case DsuStatus.INSTALLING:
                status.setText("Идёт установка");
                detail.setText(feedback==null?"Ход установки и отмена доступны в уведомлении Android.":feedback);break;
            case DsuStatus.READY:
                status.setText("GSI уже установлен");
                detail.setText("Откройте уведомление Android, чтобы запустить или удалить гостевую систему.");break;
            case DsuStatus.RUNNING:
                status.setText("Гостевая система");
                detail.setText("Для возврата в основную систему используйте уведомление DSU.");break;
            default:
                status.setText(reason==null?"Проверка DSU…":"Только проверка GSI");
                detail.setText(reason==null?"Подключение к Android":reason);
        }
        explain.setText(prepared?"Нажмите SHA-256, чтобы сверить образ с данными издателя. В расчёт входит 1 ГБ запаса. Успешная проверка не гарантирует загрузку.":
                "Выбирайте GSI из доверенного источника. Программа проверит формат и подготовит временную копию. ZIP с прошивкой телефона не подойдёт.");
    }
    private void proceed(){
        if(job.busy){job.clear();render();return;}
        if(job.image==null){
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            try{startActivityForResult(pick,PICK);}
            catch(RuntimeException missing){toast("Не найден системный выбор файлов");}
            return;
        }
        if(confirming||pending()||state!=DsuStatus.IDLE||job.free()<required())return;
        DsuImage.Result chosen=job.image;
        AlertDialog confirm=new AlertDialog.Builder(this)
                .setTitle("Установить гостевую систему?")
                .setMessage(job.name+"\n\nОбраз "+size(chosen.bytes)+"  ·  Данные "+userdata+" ГБ\n\n"+
                        "Используйте только совместимую GSI. Проверьте подпись у издателя. "+
                        "Android может запросить разблокировку. Запуск однократный, автоматической перезагрузки нет.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Продолжить",(dialog,id)->{
                    if(!started||job.image!=chosen||state!=DsuStatus.IDLE)return;
                    confirming=true;connect(); // Query status again immediately before requesting verification.
                }).create();
        confirm.show();
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private void send(){
        if(job.image==null||job.free()<required())return;
        try{
            Uri uri=DsuProvider.authorize(this);
            startActivity(DsuStatus.request(uri,job.image.bytes,userdata*GIB));
            feedback="Запрос передан Android. Проверьте системное уведомление.";
            page.postDelayed(resumeCheck,4000);
        }catch(RuntimeException refused){
            DsuProvider.revoke(this);
            feedback="Android не открыл установщик DSU";
            job.refresh();
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            feedback=null;
            job.start(data.getData());
        }
    }
}
