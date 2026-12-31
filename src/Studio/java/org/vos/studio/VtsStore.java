package org.vos.studio;

import android.app.Activity;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockFace;
import org.vos.glass.Looks;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Local V Theme Store. Only canonical theme data is retained, never a document URI. */
final class VtsStore {
    private static final int IMPORT=702,EXPORT=703;
    private final StudioActivity ui;
    private final SharedPreferences library;
    private final LinearLayout list;
    private final TextView color,heading;
    private String pendingExport;
    private boolean reading;
    private final Bitmap[] thumbnails=new Bitmap[FirstBoot.WALL.length];

    VtsStore(StudioActivity ui, Bundle state){
        this.ui=ui;
        library=ui.getSharedPreferences("vts-library",0);
        LinearLayout bar=ui.row();
        heading=ui.txt("V Theme Store",24,600,ui.white);
        ui.flex(bar,heading,-2,0);
        TextView back=ui.pill("К стилям",()->ui.scroll.smoothScrollTo(0,0));back.setTextSize(14);
        bar.addView(back,ui.dp(92),ui.dp(40));
        ui.add(ui.page,bar,-2,22);
        color=ui.pill("",this::editAccent);
        color.setPadding(ui.dp(18),0,ui.dp(18),0);color.setCompoundDrawablePadding(ui.dp(9));
        ui.add(ui.page,color,48,13);
        LinearLayout tools=ui.row();
        ui.flex(tools,ui.pill("Импорт .vts",this::pick),48,0);
        ui.flex(tools,ui.pill("Экспорт .vts",()->nameTheme(true)),48,10);
        ui.add(ui.page,tools,-2,10);
        ui.add(ui.page,ui.pill("Сохранить в библиотеку",()->nameTheme(false)),48,10);
        collection();
        ui.add(ui.page,ui.txt("Мои темы",18,560,ui.white),-2,20);
        list=ui.column();
        ui.add(ui.page,list,-2,4);
        render();
        if(state!=null)pendingExport=state.getString("vts-export");
    }
    void show(){
        ui.scroll.smoothScrollTo(0,Math.max(0,((LinearLayout)heading.getParent()).getTop()-ui.dp(14)));
    }
    void saveState(Bundle out){
        out.putString("vts-export",pendingExport);
    }
    void updateColor(){
        color.setText("Цвет акцента  "+ui.accentHex);
        swatch(color,ui.accentHex,21);
    }
    private void swatch(TextView label,String hex,int side){
        GradientDrawable dot=ui.shape(Color.parseColor(hex),side);
        dot.setBounds(0,0,ui.dp(side),ui.dp(side));dot.setStroke(ui.dp(1),0x88ffffff);
        label.setCompoundDrawables(dot,null,null,null);
    }
    private EditText input(String value,String hint){
        EditText t=new EditText(ui);t.setSingleLine(true);t.setHint(hint);
        t.setText(value);t.selectAll();t.setSelectAllOnFocus(true);
        return t;
    }
    private AlertDialog editor(EditText field,String title,String action){
        LinearLayout wrap=ui.column();
        wrap.setPadding(ui.dp(22),ui.dp(12),ui.dp(22),0);ui.add(wrap,field,-2,0);
        return new AlertDialog.Builder(ui).setTitle(title).setView(wrap)
            .setNegativeButton("Отмена",null).setPositiveButton(action,null).show();
    }
    private void editAccent(){
        ColorPicker.show(ui,"Цвет акцента",ui.accent,rgb->{
            ui.accentHex="#"+ClockDesign.hex(rgb);
            ui.refresh();ui.scroll.smoothScrollTo(0,0);
        });
    }
    private void nameTheme(boolean export){
        EditText name=input(ui.themeName,"Название темы");
        AlertDialog d=editor(name,export?"Экспорт темы":"Название темы",export?"Выбрать файл":"Сохранить");
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                VtsTheme theme=ui.current(name.getText().toString());
                d.dismiss();
                if(export)writeDocument(theme);else{save(theme);ui.themeName=theme.name;ui.refresh();}
            }catch(IOException e){name.setError("От 1 до 40 символов без управляющих знаков");}
        });
    }
    private void save(VtsTheme theme){
        String data=theme.json();
        if(library.getAll().containsValue(data)){ui.toast("Эта тема уже в библиотеке");return;}
        library.edit().putString(UUID.randomUUID().toString(),data).apply();
        render();ui.toast("Тема сохранена в библиотеку");
    }
    private void remove(String key,VtsTheme theme){
        new AlertDialog.Builder(ui).setTitle("Удалить «"+theme.name+"»?")
            .setMessage("Тема исчезнет из библиотеки. Оформление телефона и файлы останутся без изменений.")
            .setNegativeButton("Отмена",null)
            .setPositiveButton("Удалить",(dialog,which)->{library.edit().remove(key).apply();render();}).show();
    }
    private ImageView thumbnail(int index){
        if(thumbnails[index]==null){
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inSampleSize=8;
            thumbnails[index]=BitmapFactory.decodeResource(ui.getResources(),FirstBoot.WALL[index],opts);
        }
        ImageView wall=new ImageView(ui);wall.setImageBitmap(thumbnails[index]);
        wall.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wall.setBackground(ui.shape(0xff152338,12));wall.setClipToOutline(true);
        return wall;
    }
    private void collection(){
        LinearLayout row=null;
        int n=0;
        for(String file:new String[]{"height.vts","pearl.vts","horizon.vts","aurora.vts","neon.vts","paper.vts","arcade.vts","silk.vts","frost.vts","expressive.vts","dots.vts","twilight.vts","lagoon.vts","dusk.vts","matcha.vts","apricot.vts"}){
            VtsTheme theme;
            try(InputStream input=ui.getAssets().open(file)){theme=VtsTheme.parse(input);}
            catch(IOException unavailable){continue;}
            if(n==0)ui.add(ui.page,ui.txt("Коллекция vOS",18,560,ui.white),-2,20);
            if(n%2==0){row=ui.row();ui.add(ui.page,row,-2,10);}
            LinearLayout card=ui.row();ui.lens(card,23,0);
            card.setPadding(ui.dp(10),ui.dp(9),ui.dp(7),ui.dp(9));
            FrameLayout sample=new FrameLayout(ui);
            sample.addView(thumbnail(theme.wallpaper),ui.match());
            ClockDesign d=ClockDesign.read(theme.dial,theme.appearance);
            ClockFace digits=new ClockFace(ui);
            digits.sample("0936");
            digits.configure(d,thumbnails[theme.wallpaper],theme.glassEnabled&&Looks.glass(theme.appearance));
            int width=ui.dp(38)*d.width/100,height=ui.dp(38)*d.height/100;
            FrameLayout.LayoutParams rect=new FrameLayout.LayoutParams(width,height);
            rect.leftMargin=ui.dp(2)+(ui.dp(38)-width)*d.x/100;
            rect.topMargin=ui.dp(8)+(ui.dp(35)-height)*d.y/100;
            sample.addView(digits,rect);
            card.addView(sample,ui.dp(42),ui.dp(70));
            LinearLayout labels=ui.column();
            TextView title=ui.txt(theme.name,14,540,ui.white);
            title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
            title.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,2);
            ui.add(labels,title,35,0);
            String detail=theme.material();
            if(detail.equals(theme.name))detail=new String[]{"","","","Сегменты","Антиква","Пиксели","Градиент"}[theme.appearance];
            TextView glass=ui.txt(detail,12,420,ui.soft);
            glass.setSingleLine(true);glass.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,2);
            glass.setCompoundDrawablePadding(ui.dp(6));swatch(glass,theme.accent,13);
            ui.add(labels,glass,18,4);
            ui.flex(card,labels,-2,9);
            card.setContentDescription("Предпросмотр темы «"+theme.name+"»");
            ui.action(card,()->ui.preview(theme,true));ui.flex(row,card,-2,10*(n%2));
            n++;
        }
    }
    private void render(){
        list.removeAllViews();
        ArrayList<Map.Entry<String,?>> entries=new ArrayList<>(library.getAll().entrySet());
        ArrayList<Saved> saved=new ArrayList<>();
        for(Map.Entry<String,?> entry:entries){
            try{saved.add(new Saved(entry.getKey(),VtsTheme.parse(String.valueOf(entry.getValue()))));}
            catch(IOException ignored){}
        }
        Collections.sort(saved,(a,b)->a.theme.name.compareToIgnoreCase(b.theme.name));
        if(saved.isEmpty()){
            TextView tip=ui.txt("Импортируйте файл .vts из «Загрузок» или сохраните своё оформление.",14,420,ui.soft);
            tip.setGravity(Gravity.CENTER);ui.add(list,tip,-2,2);
        }
        for(Saved item:saved){
            VtsTheme theme=item.theme;
            LinearLayout row=ui.row();ui.lens(row,25,0);
            row.setPadding(ui.dp(12),ui.dp(10),ui.dp(6),ui.dp(10));
            LinearLayout preview=ui.row();
            preview.addView(thumbnail(theme.wallpaper),ui.dp(39),ui.dp(55));
            LinearLayout labels=ui.column();
            TextView name=ui.txt(theme.name,16,570,ui.white);
            name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);
            ui.add(labels,name,-2,0);
            TextView info=ui.txt(theme.accent+"  ·  "+theme.columns+" в ряд",13,430,ui.soft);
            info.setSingleLine(true);info.setCompoundDrawablePadding(ui.dp(6));swatch(info,theme.accent,13);
            ui.add(labels,info,-2,6);ui.flex(preview,labels,-2,12);
            preview.setContentDescription("Предпросмотр темы «"+theme.name+"»");
            ui.action(preview,()->ui.preview(theme,true));ui.flex(row,preview,-2,0);
            ImageView delete=new ImageView(ui);delete.setImageResource(R.drawable.ic_close);
            delete.setPadding(ui.dp(14),ui.dp(14),ui.dp(14),ui.dp(14));
            delete.setContentDescription("Удалить тему «"+theme.name+"»");
            ui.action(delete,()->remove(item.key,theme));row.addView(delete,ui.dp(48),ui.dp(48));
            ui.add(list,row,-2,8);
        }
    }
    private static final class Saved{
        final String key;final VtsTheme theme;
        Saved(String key,VtsTheme theme){this.key=key;this.theme=theme;}
    }
    private void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{ui.startActivityForResult(i,IMPORT);}
        catch(Exception e){ui.toast("Не удалось открыть приложение «Файлы»");}
    }
    private void writeDocument(VtsTheme theme){
        String file=theme.name.replaceAll("[^\\p{L}\\p{N} _.-]","_")+".vts";
        pendingExport=theme.json();
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(VtsTheme.MIME).putExtra(Intent.EXTRA_LOCAL_ONLY,true).putExtra(Intent.EXTRA_TITLE,file);
        try{ui.startActivityForResult(i,EXPORT);}
        catch(Exception e){pendingExport=null;ui.toast("Не удалось открыть приложение «Файлы»");}
    }
    void result(int request,int result,Intent data){
        if(request!=IMPORT&&request!=EXPORT)return;
        String json=pendingExport;
        if(request==EXPORT)pendingExport=null;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==IMPORT){read(uri);return;}
        if(json==null||!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()))return;
        new Thread(()->{
            try{
                try(OutputStream output=ui.getContentResolver().openOutputStream(uri,"wt")){
                    if(output==null)throw new IOException();
                    output.write(json.getBytes(StandardCharsets.UTF_8));
                }
                ui.runOnUiThread(()->ui.toast("Файл .vts сохранён"));
            }catch(Exception e){ui.runOnUiThread(()->ui.toast("Не удалось записать файл .vts"));}
        },"vts-export").start();
    }
    void external(Intent intent){
        if(Intent.ACTION_VIEW.equals(intent.getAction())&&intent.getData()!=null)read(intent.getData());
    }
    private boolean themeFile(Uri uri){
        ContentResolver resolver=ui.getContentResolver();
        String name=uri.getLastPathSegment();
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);
        }catch(Exception ignored){}
        return (name!=null&&name.toLowerCase(Locale.ROOT).endsWith(".vts"))||VtsTheme.MIME.equals(resolver.getType(uri));
    }
    private void read(Uri uri){
        if(reading||!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()))return;
        reading=true;
        new Thread(()->{
            try{
                if(!themeFile(uri))throw new IOException("extension");
                VtsTheme theme;
                try(InputStream input=ui.getContentResolver().openInputStream(uri)){
                    if(input==null)throw new IOException();
                    theme=VtsTheme.parse(input);
                }
                ui.runOnUiThread(()->{
                    reading=false;
                    if(ui.isFinishing()||ui.isDestroyed())return;
                    new AlertDialog.Builder(ui).setTitle("Импортировать «"+theme.name+"»?")
                        .setMessage(FirstBoot.NAMES[theme.wallpaper]+"  ·  "+theme.accent+"\n"+theme.material()+"  ·  Сетка "+theme.columns+" в ряд\n\nТема откроется для просмотра. Чтобы изменить оформление телефона, нажмите «Применить тему».")
                        .setNegativeButton("Отмена",null).setPositiveButton("Импортировать",(d,w)->{
                            save(theme);ui.preview(theme,true);
                        }).show();
                });
            }catch(Exception e){
                ui.runOnUiThread(()->{reading=false;ui.toast("Не удалось открыть тему. Нужен файл .vts версии 1 до 32 КиБ.");});
            }
        },"vts-import").start();
    }
}
