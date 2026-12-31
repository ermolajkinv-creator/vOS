package org.vos.studio;

import android.app.Dialog;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.view.ViewOutlineProvider;
import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.content.SharedPreferences;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;

/** Stable action IDs keep the user's layout independent of localized labels and APK resource IDs. */
final class ControlGrid {
    private final ControlActivity ui;
    private final SharedPreferences preferences;
    private final LinearLayout holder;
    private final LinkedHashMap<String,ImageView> buttons=new LinkedHashMap<>();
    private final LinkedHashMap<String,View> tiles=new LinkedHashMap<>();
    private final LinkedHashMap<String,Integer> icons=new LinkedHashMap<>();
    private final ArrayList<String> order=new ArrayList<>();
    private final int side;
    private final Runnable themes,settings;
    private static final String KEY="visible-tile-ids";

    ControlGrid(ControlActivity context,Runnable themes,Runnable settings){
        ui=context;this.themes=themes;this.settings=settings;
        preferences=ui.getSharedPreferences("controls",0);
        holder=ui.column();holder.setClipChildren(false);
        side=ui.clamp(Math.round(ui.getResources().getConfiguration().screenWidthDp*.17f),44,78);
    }
    ImageView add(String id,int icon,String title,Runnable run){
        ImageView v;
        if(ui.appearance==1){
            v=new ImageView(ui);v.setImageResource(icon);v.setContentDescription(title);
            tiles.put(id,new Capsule(ui,v,title,run));
        }else{
            v=ui.icon(icon,title,26,run);
            v.setTooltipText(title);
            int p=ui.dp((side-26)*.5f);
            v.setPadding(p,p,p,p);ui.lens(v,ui.corners(40),0);
            if(ui.appearance>=3)v.setColorFilter(ui.bright());
            tiles.put(id,v);
        }
        buttons.put(id,v);icons.put(id,icon);return v;
    }
    /** The clip follows the press, then springs to the selected or resting shape. */
    static final class Capsule extends LinearLayout {
        final ControlActivity ui;
        final TextView label;
        final ImageView icon;
        final ControlSpring morph;
        float roundness;
        Capsule(ControlActivity context,ImageView icon,String title,Runnable run){
            super(context);ui=context;this.icon=icon;
            setGravity(Gravity.CENTER_VERTICAL);setOrientation(HORIZONTAL);
            setPadding(ui.dp(13),0,ui.dp(11),0);
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(icon,ui.dp(22),ui.dp(22));
            label=ui.txt(title,14,570,ui.white);label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,2);
            ui.flex(this,label,44,9);
            setContentDescription(title);setTooltipText(title);ui.action(this,run);
            setOutlineProvider(new ViewOutlineProvider(){
                @Override public void getOutline(View view,Outline out){
                    float max=view.getHeight()*.5f;
                    float radius=ui.dp(16)+(max-ui.dp(16))*Math.max(0,Math.min(1,roundness));
                    out.setRoundRect(0,0,view.getWidth(),view.getHeight(),radius);
                }
            });
            setClipToOutline(true);
            morph=new ControlSpring(26,.57,(p,v,done)->{
                roundness=p;invalidateOutline();
                if(done)ui.lens(this,isSelected()?18:32,isSelected()?ControlActivity.ACTIVE:0);
            });
            select(false,false);
        }
        private void morph(boolean animate){
            boolean on=isSelected();
            float target=isPressed()?(on?.9f:.15f):(on?0f:1f);
            if(animate&&ValueAnimator.areAnimatorsEnabled()){
                ui.lens(this,15,on?ControlActivity.ACTIVE:0);
                morph.to(target);
            }else morph.snap(target);
        }
        void select(boolean on,boolean animate){
            setSelected(on);
            int color=on?ui.ink():ui.white;
            icon.setColorFilter(color);label.setTextColor(color);
            morph(animate);
        }
        @Override public void setPressed(boolean pressed){
            super.setPressed(pressed);
            if(morph!=null)morph(true);
        }
        @Override protected void onDetachedFromWindow(){
            morph.stop();super.onDetachedFromWindow();
        }
        @Override protected void onAttachedToWindow(){
            super.onAttachedToWindow();morph(false);
        }
    }
    private ArrayList<String> defaults(){
        return new ArrayList<>(new ArrayList<>(buttons.keySet()).subList(0,Math.min(12,buttons.size())));
    }
    ArrayList<View[]> attach(){
        ui.add(ui.page,holder,-2,0);
        String ids=preferences.getString(KEY,null);
        if(ids==null)order.addAll(defaults());
        else for(String id:ids.split(","))if(buttons.containsKey(id)&&!order.contains(id))order.add(id);
        return render();
    }
    private ArrayList<View[]> render(){
        ArrayList<View[]> groups=new ArrayList<>();
        for(int i=0;i<holder.getChildCount();i++)((LinearLayout)holder.getChildAt(i)).removeAllViews();
        holder.removeAllViews();
        int columns=ui.appearance==1?2:4;
        for(int i=0;i<order.size();i+=columns){
            LinearLayout row=ui.row();row.setClipChildren(false);
            ui.add(holder,row,-2,ui.appearance==1?8:(i==0?14:16));
            View[] items=new View[Math.min(columns,order.size()-i)];
            for(int j=0;j<columns;j++){
                View item;
                if(j<items.length){
                    item=tiles.get(order.get(i+j));items[j]=item;
                }else item=new View(ui);
                if(columns==2){
                    ui.flex(row,item,i==0?58:51,j==0?0:8);
                }else{
                    if(j>0)ui.flex(row,new View(ui),1,0);
                    row.addView(item,ui.dp(side),ui.dp(side));
                }
            }
            groups.add(items);
        }
        holder.post(ui.light::moved);
        return groups;
    }
    void edit(){
        if(ui.entrance!=null&&ui.entrance.isRunning())ui.entrance.end();
        new Editor().show();
    }
    private final class Editor {
        final Dialog dialog=new Dialog(ui);
        final ArrayList<String> draft=new ArrayList<>(order);
        final ScrollView scroll=new ScrollView(ui);
        final LinearLayout list=ui.column();
        void show(){
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout sheet=ui.column();
            int base=ui.appearance==0?0xff1a2336:ui.appearance==1?ui.ink():0xff131313;
            if(ui.appearance>=3)base=ui.foreground();
            sheet.setBackground(ui.shape(base,ui.corners(ui.appearance==2?18:28)));
            sheet.setPadding(ui.dp(14),ui.dp(16),ui.dp(14),ui.dp(12));
            LinearLayout header=ui.row();
            ui.flex(header,ui.txt("Кнопки шторки",19,620,ui.white),-2,4);
            header.addView(ui.icon(R.drawable.ic_close,"Отмена",20,dialog::dismiss),ui.dp(44),ui.dp(44));
            ui.add(sheet,header,-2,0);
            LinearLayout shortcuts=ui.row();
            ui.flex(shortcuts,chip("Темы",()->{dialog.dismiss();themes.run();}),42,0);
            ui.flex(shortcuts,chip("Настройки",()->{dialog.dismiss();settings.run();}),42,8);
            ui.add(sheet,shortcuts,-2,6);
            scroll.addView(list,new ScrollView.LayoutParams(-1,-2));scroll.setVerticalScrollBarEnabled(false);
            LinearLayout.LayoutParams body=new LinearLayout.LayoutParams(-1,0,1);
            body.topMargin=ui.dp(12);body.bottomMargin=ui.dp(10);sheet.addView(scroll,body);
            LinearLayout footer=ui.row();
            ui.flex(footer,chip("Сбросить",()->{
                draft.clear();draft.addAll(defaults());draw();scroll.scrollTo(0,0);
            }),46,0);
            TextView done=chip("Готово",()->{
                order.clear();order.addAll(draft);
                preferences.edit().putString(KEY,String.join(",",order)).apply();
                render();dialog.dismiss();
            });
            done.setTextColor(ui.appearance>=3?ui.foreground():ui.appearance==2?0xff000000:0xff162134);
            done.setBackground(ui.shape(ui.appearance==1?ui.pastel():ui.bright(),ui.corners(24)));
            ui.flex(footer,done,46,8);ui.add(sheet,footer,-2,0);
            draw();
            dialog.setContentView(sheet);
            Window window=dialog.getWindow();
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setDimAmount(.43f);
            dialog.show();
            window.setLayout(Math.min(ui.dp(440),ui.root.getWidth()-ui.dp(24)),
                    Math.min(ui.dp(770),Math.round(ui.root.getHeight()*.87f)));
        }
        TextView chip(String label,Runnable action){
            TextView t=ui.txt(label,15,530,ui.white);t.setGravity(Gravity.CENTER);
            if(ui.appearance==2)t.setTypeface(Typeface.MONOSPACE);
            if(ui.appearance!=0){
                t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);
                t.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
            }
            t.setBackground(ui.shape(0x20ffffff,ui.corners(24)));ui.action(t,action);return t;
        }
        void draw(){
            list.removeAllViews();
            ui.add(list,ui.txt("В шторке · "+draft.size(),14,560,ui.soft),30,0);
            for(String key:draft)item(key,true);
            if(draft.size()<buttons.size()){
                ui.add(list,ui.txt("Скрытые",14,560,ui.soft),30,10);
                for(String key:buttons.keySet())if(!draft.contains(key))item(key,false);
            }
        }
        void move(String key,int step){
            int index=draft.indexOf(key),next=index+step;
            if(index<0||next<0||next>=draft.size())return;
            Collections.swap(draft,index,next);draw();
            scroll.post(()->{
                View item=list.getChildAt(next+1);
                if(item==null)return;
                if(item.getTop()<scroll.getScrollY())scroll.smoothScrollTo(0,item.getTop());
                if(item.getBottom()>scroll.getScrollY()+scroll.getHeight())
                    scroll.smoothScrollTo(0,item.getBottom()-scroll.getHeight());
            });
        }
        void item(String key,boolean visible){
            String name=buttons.get(key).getContentDescription().toString();
            LinearLayout row=ui.row();
            ImageView glyph=new ImageView(ui);glyph.setImageResource(icons.get(key));
            row.addView(glyph,ui.dp(22),ui.dp(22));
            TextView label=ui.txt(name,14,470,ui.white);
            label.setMaxLines(2);label.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,2);
            ui.flex(row,label,46,9);
            if(visible){
                int pos=draft.indexOf(key);
                button(row,R.drawable.ic_qs_up,"Выше · "+name,pos>0,()->move(key,-1));
                button(row,R.drawable.ic_qs_down,"Ниже · "+name,pos+1<draft.size(),()->move(key,1));
            }
            Runnable toggle=()->{if(visible)draft.remove(key);else draft.add(key);draw();};
            ui.action(label,toggle);
            button(row,visible?R.drawable.ic_qs_remove:R.drawable.ic_qs_add,
                    (visible?"Скрыть · ":"Добавить · ")+name,true,toggle);
            ui.add(list,row,48,1);
        }
        void button(LinearLayout row,int icon,String name,boolean enabled,Runnable click){
            ImageView v=ui.icon(icon,name,21,click);v.setTooltipText(name);
            if(icon==R.drawable.ic_qs_remove&&ui.appearance==2)v.setColorFilter(ui.accent);
            if(icon==R.drawable.ic_qs_add&&ui.appearance>=3)v.setColorFilter(ui.bright());
            if(icon==R.drawable.ic_qs_add&&ui.appearance==1)v.setColorFilter(ui.pastel());
            v.setEnabled(enabled);v.setAlpha(enabled?1f:.22f);
            row.addView(v,ui.dp(44),ui.dp(44));
        }
    }
}
