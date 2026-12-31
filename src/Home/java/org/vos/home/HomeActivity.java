package org.vos.home;

import android.app.Activity;
import org.vos.glass.SoftGlass;
import org.vos.glass.Looks;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockFace;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.*;
import android.content.pm.LauncherApps;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.*;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A wallpaper-backed home, local search and a user-managed dock. */
public final class HomeActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String STUDIO = "org.vos.studio";
    private static final String[] KEYS = {"vos_style","vos_glass","vos_columns","vos_accent","vos_themed_icons","vos_glass_enabled","vos_dial","vos_appearance","vos_frosted"};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HomeOrder order = new HomeOrder();
    private LinkedHashMap<String,Apps.Entry> installed = new LinkedHashMap<>();
    private final DrawerAdapter adapter = new DrawerAdapter();
    private SharedPreferences prefs;
    private Apps apps;
    private IconStyle icons, restoreIcons;
    private IconEditor iconEditor;
    private LauncherApps launcher;
    private FrameLayout root;
    private LinearLayout home, drawer, pins, dock, header, middle;
    private ScrollView scroll;
    private GridView grid;
    private EditText search;
    private TextView find, empty, cancel;
    private ImageView controls;
    private ClockFace dial;
    private WidgetStack stack;
    private ClockDesign design=ClockDesign.defaults(0);
    private String recipe;
    private int appearance,accent;
    private boolean frosted;
    private TextClock calendar;
    private LinearLayout clockBox;
    private Bitmap lens;
    private final SoftGlass.Scene light=new SoftGlass.Scene();
    private int style = -1, strength, columns = 4;
    private boolean glassEnabled=true;
    private int width, height, side, top, bottom, keyboard;
    private boolean open, compact, dragging, started, returning;
    private HomeMotion motion;
    private int scanSerial;
    private float downX, downY;
    private boolean swipe, consumed, fromTop, fromBottom;
    private String swapKey, openFolderId, restoreFolderId;
    private Dialog sheet;
    private final Runnable changed = this::reload;
    private final ContentObserver configObserver = new ContentObserver(ui) {
        @Override public void onChange(boolean self) { pullTheme(); }
    };
    private final LauncherApps.Callback packages = new LauncherApps.Callback() {
        private void refresh() {
            apps.clearCache();
            ui.removeCallbacks(changed);
            ui.postDelayed(changed, 175);
        }
        @Override public void onPackageRemoved(String p, UserHandle u) { refresh(); }
        @Override public void onPackageAdded(String p, UserHandle u) { refresh(); }
        @Override public void onPackageChanged(String p, UserHandle u) { refresh(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { refresh(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { refresh(); }
    };

    private int dp(float d) { return Math.round(d * getResources().getDisplayMetrics().density); }
    private LinearLayout row(boolean horizontal) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        return l;
    }
    private LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }
    private TextView text(String value, int sp, boolean medium) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        return t;
    }
    private void shadow(TextView t) {
        t.setShadowLayer(dp(4), 0, dp(1), 0x90000000);
    }
    private void glass(View v, int radius, boolean panel) {
        if(panel&&!glassEnabled)v.setBackgroundColor(IconStyle.PANELS[appearance]);
        else if(panel&&!frosted)v.setBackground(new Glass(v,lens,Math.max(style,0),strength,dp(radius),true));
        else v.setBackground(new SoftGlass(v,light,dp(radius),0));
    }
    private int setting(String key, int fallback, int low, int high) {
        try {
            return Math.max(low, Math.min(high, Settings.Secure.getInt(getContentResolver(),key,fallback)));
        } catch (SecurityException unavailable) { return fallback; }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) restoreFolderId = state.getString("activeFolder");
        prefs = getSharedPreferences("layout",MODE_PRIVATE);
        launcher = getSystemService(LauncherApps.class);
        icons = new IconStyle(prefs.getInt("iconScale",100),prefs.getInt("iconShape",IconStyle.AUTO),
                prefs.getBoolean("labels",true));
        if (state!=null && state.containsKey("draftScale"))
            restoreIcons = new IconStyle(state.getInt("draftScale"),state.getInt("draftShape"),
                    state.getBoolean("draftLabels"));
        apps = new Apps(this, dp(64));
        apps.setShape(icons.shape);
        getWindow().setDecorFitsSystemWindows(false);
        root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x37040b1a,0x08040b1a,0x08040b1a,0x45040b1a}));
        buildHome();
        buildDrawer();
        motion = new HomeMotion(home, drawer, search, grid);
        HomeMotion.feedback(controls);
        HomeMotion.feedback(find);
        HomeMotion.feedback(cancel);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (width != r-l || height != b-t) {
                width = r-l;
                height = b-t;
                ui.post(this::resize);
            }
        });
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            side = Math.max(bars.left,bars.right);
            top = bars.top;
            bottom = bars.bottom;
            keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
            padding();
            return insets;
        });
        setContentView(root);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goHome);
        for (String key : KEYS) {
            try { getContentResolver().registerContentObserver(Settings.Secure.getUriFor(key),false,configObserver); }
            catch (SecurityException unavailable) { /* Refreshed on resume. */ }
        }
        pullTheme();
    }

    private void pullTheme() {
        int next = setting(KEYS[0],0,0,IconStyle.SEEDS.length-1);
        int glass = setting(KEYS[1],75,0,100);
        int count = setting(KEYS[2],4,4,6);
        int mode=setting("vos_appearance",0,0,IconStyle.PANELS.length-1);
        String code=null;
        int seed=IconStyle.SEEDS[next];
        try{
            code=Settings.Secure.getString(getContentResolver(),"vos_dial");
            String hex=Settings.Secure.getString(getContentResolver(),"vos_accent");
            if(hex!=null)seed=Color.parseColor(hex);
        }catch(RuntimeException ignored){}
        boolean frost=setting("vos_frosted",0,0,1)!=0;
        boolean changed=frost!=frosted||mode!=appearance||!TextUtils.equals(code,recipe)||seed!=accent;
        appearance=mode;recipe=code;accent=seed;
        design=ClockDesign.read(code,mode);
        boolean colorsChanged = apps.updatePalette(next, setting("vos_themed_icons",1,0,1)==1,mode);
        boolean enabled=Looks.glass(mode)&&setting("vos_glass_enabled",1,0,1)!=0;
        if (!changed && glassEnabled==enabled && !colorsChanged && style == next && glass == strength && columns == count) return;
        boolean reloadLens=enabled && (!glassEnabled||style!=next||frost!=frosted);
        frosted=frost;
        glassEnabled=enabled;
        if(!enabled)lens=null;
        if (reloadLens) {
            lens = null;
            worker.execute(() -> {
                Bitmap result = Glass.lensSource(getApplicationContext(),next,frost);
                ui.post(() -> {
                    if (!glassEnabled || style != next || frosted!=frost || isDestroyed()) return;
                    lens = result;
                    refreshGlass();
                });
            });
        }
        style = next;
        strength = glass;
        columns = count;
        refreshGlass();
        resize();
    }

    private void refreshGlass() {
        light.style(appearance,accent);light.frosted(frosted);
        if(glassEnabled)light.set(lens,strength);else light.solid();
        dial.configure(design,glassEnabled?lens:null,glassEnabled);
        if (stack!=null && stack.getVisibility()==View.VISIBLE) {
            int radius=appearance==5?13:appearance==2?20:appearance==1?34:27;
            stack.style(appearance,accent,radius);
            glass(stack.surface,radius,false);
        }
        if(prefs.getBoolean("dockGlass",false))glass(dock, compact ? 25 : 31, false);
        else dock.setBackground(null);
        glass(find, 19, false);
        glass(controls, 26, false);
        glass(drawer, 0, true);
        glass(search, 23, false);
        search.setPadding(dp(16),0,dp(14),0);
    }

    private void padding() {
        int margin = Math.max(dp(14)+side, (width-dp(520))/2);
        home.setPadding(margin,top,margin,bottom+dp(compact?4:9));
        drawer.setPadding(side+dp(16),top+dp(12),side+dp(16),Math.max(keyboard,bottom));
    }

    private void resize() {
        if (isDestroyed()) return;
        compact = height > 0 && height-top-bottom < dp(550);
        alignClock();
        header.setVisibility(!compact && prefs.getBoolean("clock",true) ? View.VISIBLE : View.GONE);
        grid.setNumColumns(columns);
        padding();
        refreshGlass();
        displayPins();
        adapter.notifyDataSetChanged();
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        launcher.registerCallback(packages,ui);
        reload();
    }

    @Override protected void onResume() {
        super.onResume();
        pullTheme();
        // Keep the system's window return animation and settle the individual
        // layers underneath it. No launch delay or screenshot is required.
        if (returning && !open) {
            motion.enter(header, -7, .989f, 340);
            motion.enter(stack, 6, .978f, 360);
            motion.enter(pins, 10, .971f, 365);
            motion.enter(find, 14, .936f, 390);
            motion.enter(dock, 19, .955f, 420);
        }
        returning = false;
    }

    @Override protected void onStop() {
        returning = true;
        started = false;
        launcher.unregisterCallback(packages);
        ui.removeCallbacks(changed);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (iconEditor!=null && iconEditor.owner.isShowing()) {
            IconStyle draft=iconEditor.current();
            out.putInt("draftScale",draft.scale);
            out.putInt("draftShape",draft.shape);
            out.putBoolean("draftLabels",draft.labels);
        }
        if (sheet != null && sheet.isShowing() && openFolderId != null)
            out.putString("activeFolder", openFolderId);
    }

    @Override protected void onDestroy() {
        if (sheet != null) sheet.dismiss();
        motion.cancel();
        worker.shutdownNow();
        getContentResolver().unregisterContentObserver(configObserver);
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction())) goHome();
    }

    private void reload() {
        if (!started) return;
        final int request = ++scanSerial;
        worker.execute(() -> {
            LinkedHashMap<String,Apps.Entry> found;
            try { found = apps.scan(); }
            catch (RuntimeException unavailable) { return; }
            ui.post(() -> {
                if (isDestroyed() || request != scanSerial) return;
                installed = found;
                if (prefs.contains("home")) {
                    order.restore(prefs.getString("home",""),prefs.getString("dock",""),
                            prefs.getString("folders",""),installed.keySet());
                } else {
                    order.folders.clear();
                    Apps.defaults(order,found,columns);
                }
                displayPins();
                adapter.filter(search.getText().toString());
                if (restoreIcons!=null) {
                    IconStyle saved=restoreIcons;
                    restoreIcons=null;
                    root.post(() -> {
                        if (!isDestroyed() && !isFinishing() && started) editIcons(saved);
                    });
                }
                String reopen = restoreFolderId != null ? restoreFolderId :
                        sheet != null && sheet.isShowing() ? openFolderId : null;
                restoreFolderId = null;
                if (reopen != null) {
                    if (sheet != null) sheet.dismiss();
                    root.post(() -> {
                        if (!isDestroyed() && !isFinishing() && started) openFolder(reopen);
                    });
                }
            });
        });
    }

    private void saveOrder() {
        prefs.edit().putString("home",TextUtils.join("\n",order.home))
                .putString("dock",TextUtils.join("\n",order.dock))
                .putString("folders",order.encodeFolders()).apply();
        swapKey = null;
        displayPins();
    }

    private void buildHome() {
        home = row(false);
        root.addView(home,MATCH,MATCH);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        middle = row(false);
        middle.setOnLongClickListener(this::customize);
        scroll.addView(middle,MATCH,WRAP);
        home.addView(scroll,lp(MATCH,0,1));
        header = row(true);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8),dp(39),dp(8),dp(16));
        LinearLayout timeBox = clockBox = row(false);
        dial=new ClockFace(this);
        dial.anchorToWindow();
        dial.setOnClickListener(v -> launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        dial.setOnLongClickListener(v->{editClock();return true;});
        TextClock date = calendar = new TextClock(this);
        String format = DateFormat.getBestDateTimePattern(Locale.getDefault(),"EEEEMMMMd");
        date.setFormat12Hour(format);
        date.setFormat24Hour(format);
        date.setSingleLine(true);
        date.setTextColor(Color.WHITE);
        date.setTextSize(16);
        date.setPadding(0,0,0,dp(1));
        date.setOnClickListener(v -> launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)));
        date.setOnLongClickListener(this::customize);
        shadow(date);
        timeBox.addView(date,MATCH,WRAP);
        timeBox.addView(dial,lp(MATCH,dp(98),0));
        header.addView(timeBox,lp(0,WRAP,1));
        controls = new ImageView(this);
        controls.setImageResource(R.drawable.sliders);
        controls.setScaleType(ImageView.ScaleType.CENTER);
        controls.setContentDescription(getString(R.string.center));
        controls.setOnClickListener(v -> center());
        header.addView(controls,dp(50),dp(50));
        middle.addView(header,MATCH,WRAP);
        stack=new WidgetStack(this,prefs);
        stack.setVisibility(prefs.getBoolean("widgetStack",false)?View.VISIBLE:View.GONE);
        stack.setOnClickListener(v -> openWidget());
        stack.setOnLongClickListener(this::customize);
        middle.addView(stack,lp(MATCH,dp(103),0));
        alignClock();
        middle.addView(new Space(this),lp(MATCH,0,1));
        pins = row(false);
        middle.addView(pins,MATCH,WRAP);
        find = text(getString(R.string.search),13,true);
        find.setGravity(Gravity.CENTER);
        find.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.search,0,0,0);
        find.setCompoundDrawablePadding(dp(5));
        find.setPadding(dp(10),0,dp(10),0);
        find.setOnClickListener(v -> {
            if (swapKey != null) goHome();
            else openDrawer(true);
        });
        LinearLayout.LayoutParams searchParams = lp(WRAP,dp(30),0);
        searchParams.topMargin = dp(7);
        searchParams.bottomMargin = dp(18);
        home.addView(find, searchParams);
        dock = row(true);
        dock.setGravity(Gravity.CENTER);
        home.addView(dock,MATCH,WRAP);
    }

    private void openWidget() {
        Intent primary, fallback;
        switch (stack.page()) {
            case WidgetModel.WEEK:
                primary = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                        "content://com.android.calendar/time/"+System.currentTimeMillis()));
                fallback = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR);
                break;
            case WidgetModel.POWER:
                primary = new Intent("android.intent.action.POWER_USAGE_SUMMARY");
                fallback = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
                break;
            default:
                primary = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                fallback = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                for (Apps.Entry app : installed.values()) {
                    if (app.primary && app.component.getPackageName().endsWith(".deskclock")) {
                        fallback = Intent.makeMainActivity(app.component);
                        break;
                    }
                }
        }
        try { startActivity(primary); }
        catch (ActivityNotFoundException | SecurityException unavailable) { launch(fallback); }
    }

    private void editClock(){
        launch(new Intent().setClassName(STUDIO,STUDIO+".StudioActivity").putExtra("org.vos.editClock",true));
    }
    private void alignClock(){
        int usable=Math.min(dp(520),width>0?width-2*side-dp(28):getResources().getDisplayMetrics().widthPixels-dp(28));
        int dw=usable*design.width/100;
        int dh=Math.max(dp(30),usable*design.height/100);
        int reserved=0;
        if (stack!=null && stack.getVisibility()==View.VISIBLE) {
            float density=getResources().getDisplayMetrics().density;
            int room=Math.max(0,height-top-bottom);
            int card=WidgetModel.height(Math.round(room/density),Math.round(dh/density));
            LinearLayout.LayoutParams slot=lp(MATCH,dp(card),0);
            slot.setMargins(dp(6),dp(compact || !prefs.getBoolean("clock",true)?9:0),dp(6),dp(13));
            stack.setLayoutParams(slot);
            reserved=slot.height+slot.topMargin+slot.bottomMargin;
            // Keep space for the dock, search and two normal rows. Further
            // rows scroll naturally in the original vertical container.
            if (room>0) dh=Math.min(dh,Math.max(dp(54),room-reserved-dp(398)));
        }
        int px=prefs.contains("centerClock")&&recipe==null?(prefs.getBoolean("centerClock",true)?50:0):design.x;
        int left=Math.max(0,usable-dw)*px/100;
        int rest=Math.max(0,usable-dw-left);
        int space=Math.max(dp(26),Math.min(usable, height-top-bottom-dh-reserved-dp(365)));
        int inset=appearance==0?Math.min(dp(30),space/4):0;
        header.setPadding(0,dp(7)+inset+(space-inset)*design.y/100,0,dp(16));
        clockBox.setGravity(Gravity.START);
        clockBox.setPadding(left,0,rest,0);
        dial.setLayoutParams(lp(MATCH,dh,0));
        calendar.setGravity(Gravity.CENTER_HORIZONTAL);
        calendar.setLetterSpacing(appearance==0?.014f:0);
        calendar.setAutoSizeTextTypeUniformWithConfiguration(9,appearance==0?18:16,1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        calendar.setTypeface(appearance==2||appearance==5?Typeface.MONOSPACE:Typeface.DEFAULT);
        calendar.setTextColor(design.color);
        calendar.setPadding(0,0,0,dp(6));
        controls.setVisibility(View.GONE);
    }

    private int iconSize(int cells, boolean inDock) {
        return iconSize(cells,inDock,icons.scale);
    }

    private int iconSize(int cells, boolean inDock, int percent) {
        int usable = width > 0 ? width : getResources().getDisplayMetrics().widthPixels;
        usable = Math.min(dp(520),usable-2*side-dp(32));
        int preferred = compact ? dp(43) : dp(inDock?55:54);
        return IconStyle.pixels(usable/cells,preferred,getResources().getDisplayMetrics().density,percent);
    }

    private void displayPins() {
        pins.removeAllViews();
        dock.removeAllViews();
        find.setText(swapKey == null ? R.string.search : R.string.cancel);
        find.setCompoundDrawablesRelativeWithIntrinsicBounds(swapKey == null ? R.drawable.search : 0,0,0,0);
        DesktopGrid board = new DesktopGrid();
        for (HomeOrder.Slot slot : order.layout(columns)) {
            Cell cell = makeCell(slot.key, false);
            if (cell == null) continue;
            cell.setTag(slot);
            board.addView(cell);
        }
        pins.addView(board,MATCH,WRAP);
        dock.setVisibility(order.dock.isEmpty()?View.GONE:View.VISIBLE);
        dock.setPadding(dp(5),dp(compact?2:6),dp(5),dp(compact?2:6));
        for (String key : order.dock) {
            Cell cell = makeCell(key,true);
            if (cell != null) dock.addView(cell,lp(0,WRAP,1));
        }
    }

    private final class DesktopGrid extends ViewGroup {
        private int line;
        private final Paint halo=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius=dp(126);
        private float lightX,lightY;
        private boolean lit;
        DesktopGrid() {
            super(HomeActivity.this);
            setWillNotDraw(false);
            halo.setShader(new RadialGradient(0,0,radius,
                    new int[]{0x43ffffff,(accent&0xffffff)|0x37000000,accent&0xffffff},
                    new float[]{0,.42f,1},Shader.TileMode.CLAMP));
        }
        void illuminate(View child,DragEvent e) {
            if (e.getAction()==DragEvent.ACTION_DRAG_LOCATION ||
                    e.getAction()==DragEvent.ACTION_DRAG_ENTERED) {
                lightX=child.getLeft()+e.getX();
                lightY=child.getTop()+e.getY();
                lit=true;
                invalidate();
            } else if (lit && e.getAction()!=DragEvent.ACTION_DRAG_STARTED) {
                lit=false;
                invalidate();
            }
        }
        @Override protected void onDraw(Canvas c) {
            if (!lit) return;
            c.save();
            c.translate(lightX,lightY);
            c.drawCircle(0,0,radius,halo);
            c.restore();
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), lines = 0;
            line = iconSize(columns,false) + dp(compact ? 8 : 14);
            if (icons.labels) line += dp(9) + Math.round(
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,16,getResources().getDisplayMetrics()));
            line = Math.max(line,dp(48));
            for (int i=0; i<getChildCount(); i++) {
                View child = getChildAt(i);
                HomeOrder.Slot slot = (HomeOrder.Slot)child.getTag();
                int left = w*slot.x/columns, right = w*(slot.x+slot.spanX)/columns;
                child.measure(MeasureSpec.makeMeasureSpec(right-left,MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(line*slot.spanY,MeasureSpec.EXACTLY));
                lines = Math.max(lines,slot.y+slot.spanY);
            }
            setMeasuredDimension(w,resolveSize(lines*line,heightSpec));
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i=0; i<getChildCount(); i++) {
                View child = getChildAt(i);
                HomeOrder.Slot slot = (HomeOrder.Slot)child.getTag();
                int x = (r-l)*slot.x/columns, y = line*slot.y;
                if (getLayoutDirection()==LAYOUT_DIRECTION_RTL) x = r-l-x-child.getMeasuredWidth();
                child.layout(x,y,x+child.getMeasuredWidth(),y+child.getMeasuredHeight());
            }
        }
    }

    private Cell makeCell(String key, boolean inDock) {
        Apps.Entry entry = installed.get(key);
        HomeOrder.Folder folder = order.folders.get(key);
        if (entry == null && folder == null) return null;
        Cell cell = new Cell(inDock);
        if (folder != null) bindFolder(cell,folder);
        else cell.bind(entry);
        cell.setOnClickListener(v -> {
            if (swapKey != null) {
                order.swap(swapKey,key);
                saveOrder();
            } else if (folder != null) openFolder(key);
            else startApp(entry, cell.icon);
        });
        cell.setOnLongClickListener(v -> {
            if (cell.touching) {
                swipe = false;
                cell.primed = true;
                cell.getParent().requestDisallowInterceptTouchEvent(true);
                HomeMotion.scale(cell, 1.09f);
            } else if (folder != null) folderOptions(folder);
            else options(entry);
            return true;
        });
        cell.setOnDragListener((v,event) -> {
            if (!(event.getLocalState() instanceof Cell)) return false;
            Cell source = (Cell)event.getLocalState();
            if (v.getParent() instanceof DesktopGrid) ((DesktopGrid)v.getParent()).illuminate(v,event);
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_ENTERED:
                    HomeMotion.scale(v, .86f);
                    break;
                case DragEvent.ACTION_DRAG_EXITED:
                    HomeMotion.settle(v);
                    break;
                case DragEvent.ACTION_DROP:
                    order.drop(source.pinKey,key,getString(R.string.folder));
                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    ui.post(HomeActivity.this::saveOrder);
                    dragging = false;
                    break;
                case DragEvent.ACTION_DRAG_ENDED:
                    dragging = false;
                    v.setAlpha(1f);
                    HomeMotion.settle(v);
                    break;
            }
            return true;
        });
        return cell;
    }

    private final class Cell extends LinearLayout {
        final ImageView icon;
        final TextView label;
        Apps.Entry entry;
        String pinKey;
        final boolean inDock;
        boolean touching, primed;
        float x,y;

        Cell(boolean inDock) {
            super(HomeActivity.this);
            this.inDock = inDock;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setPadding(dp(1),dp(compact?4:7),dp(1),dp(compact?4:7));
            int size = iconSize(inDock?HomeOrder.DOCK_LIMIT:columns,inDock);
            setMinimumHeight(dp(48));
            icon = new ImageView(HomeActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(icon,size,size);
            label = text("",columns==6?11:12,false);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0,dp(6),0,dp(3));
            shadow(label);
            if (!inDock) addView(label,MATCH,WRAP);
            setFocusable(true);
            setBackgroundResource(android.R.drawable.list_selector_background);
        }

        void bind(Apps.Entry app) {
            entry = app;
            pinKey = app.key;
            label.setText(app.name);
            label.setVisibility(icons.labels ? VISIBLE : GONE);
            // GridView can recycle a cell across a scale or column change.
            int size=iconSize(inDock?HomeOrder.DOCK_LIMIT:columns,inDock);
            ViewGroup.LayoutParams lp=icon.getLayoutParams();
            if (lp.width!=size) {
                lp.width=lp.height=size;
                icon.setLayoutParams(lp);
            }
            setContentDescription(app.name);
            setAlpha(swapKey != null && !swapKey.equals(entry.key) ? .6f : 1f);
            Bitmap ready = apps.cached(app);
            icon.setImageBitmap(ready);
            if (ready == null && !worker.isShutdown()) worker.execute(() -> {
                Bitmap bitmap;
                try { bitmap = apps.loadIcon(app); }
                catch (RuntimeException gone) { return; }
                ui.post(() -> {
                    if (!isDestroyed() && entry == app && bitmap != null) icon.setImageBitmap(bitmap);
                });
            });
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            // GridView owns gestures on recycled drawer items.
            if (!isClickable()) return super.onTouchEvent(event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                touching = true;
                x = event.getX();
                y = event.getY();
                HomeMotion.scale(this, .918f);
                if (inDock) motion.dockPress(dock, this);
            } else if (primed && action == MotionEvent.ACTION_MOVE &&
                    Math.hypot(event.getX()-x,event.getY()-y)>dp(10)) {
                primed = false;
                dragging = startDragAndDrop(ClipData.newPlainText("pin",pinKey),
                        new DragShadowBuilder(this),this,0);
                if (dragging) setAlpha(.38f);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                touching = false;
                HomeMotion.settle(this);
                if (inDock) HomeMotion.settle(dock);
                if (primed && action == MotionEvent.ACTION_UP) {
                    if (entry != null) options(entry);
                    else folderOptions(order.folders.get(pinKey));
                }
                primed = false;
            }
            return super.onTouchEvent(event);
        }
    }

    /** One cell opens the folder. Larger footprints expose the leading apps. */
    private void bindFolder(Cell cell, HomeOrder.Folder f) {
        HomeOrder.FolderSize format = f.size;
        boolean small = format == HomeOrder.FolderSize.COMPACT;
        cell.pinKey = f.id;
        cell.removeView(cell.icon);
        cell.label.setText(f.name);
        cell.label.setVisibility(icons.labels ? View.VISIBLE : View.GONE);
        cell.setContentDescription(f.name + ", " + getString(R.string.folder) + ", " +
                f.members.size() + ", " + format.label());
        cell.setAlpha(swapKey != null && !swapKey.equals(f.id) ? .6f : 1f);
        LinearLayout tile = row(false);
        int size = iconSize(columns,false);
        boolean slim = format.width == 1 || format.height == 1;
        glass(tile, small ? 15 : slim ? 20 : 26, false);
        int gutter = small ? size/10 : slim ? dp(4) : dp(8);
        tile.setPadding(gutter,gutter,gutter,gutter);
        LinearLayout.LayoutParams face = small ? lp(size,size,0) : lp(MATCH,0,1);
        if (!small) {
            int inset = dp(columns == 6 ? 3 : 5);
            face.setMargins(inset,0,inset,0);
        }
        cell.addView(tile,0,face);
        if (small) {
            mosaic(tile,f,0,f.members.size()<=4?2:3);
            return;
        }

        int direct = format.shortcuts(f.members.size());
        for (int i=0; i<format.height; i++) {
            LinearLayout strip = row(true);
            tile.addView(strip, lp(MATCH,0,1));
            for (int j=0; j<format.width; j++) {
                int index = i*format.width+j;
                View target;
                if (index == format.width*format.height-1) {
                    // Taps here bubble to the folder cell. This leaves an area
                    // for dragging the entire folder as well as opening it.
                    LinearLayout more = row(false);
                    int pad = dp(slim?3:6);
                    more.setPadding(pad,pad,pad,pad);
                    if (f.members.size() > direct) {
                        mosaic(more,f,direct,2);
                    } else {
                        ImageView symbol = new ImageView(this);
                        symbol.setImageResource(R.drawable.folder_open);
                        symbol.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                        more.addView(symbol,MATCH,MATCH);
                    }
                    target = more;
                } else if (index < direct) {
                    Apps.Entry entry = installed.get(f.members.get(index));
                    ImageView preview = mini(entry,dp(slim?2:4));
                    if (entry != null && swapKey == null) {
                        preview.setContentDescription(entry.name);
                        preview.setOnClickListener(v -> startApp(entry,v));
                        preview.setOnLongClickListener(v -> { folderOptions(f); return true; });
                        HomeMotion.feedback(preview);
                    }
                    target = preview;
                } else {
                    target = new Space(this);
                }
                strip.addView(target,lp(0,MATCH,1));
            }
        }
    }

    private void mosaic(LinearLayout tile, HomeOrder.Folder f, int first, int count) {
        for (int i=0; i<count; i++) {
            LinearLayout strip = row(true);
            tile.addView(strip,lp(MATCH,0,1));
            for (int j=0; j<count; j++) {
                int index = first+i*count+j;
                Apps.Entry e = index < f.members.size() ? installed.get(f.members.get(index)) : null;
                strip.addView(e == null ? new Space(this) : mini(e,dp(1)),lp(0,MATCH,1));
            }
        }
    }

    private ImageView mini(Apps.Entry entry, int inset) {
        ImageView image = new ImageView(this);
        image.setPadding(inset,inset,inset,inset);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (entry == null) return image;
        image.setTag(entry);
        Bitmap cached = apps.cached(entry);
        if (cached != null) image.setImageBitmap(cached);
        else if (!worker.isShutdown()) worker.execute(() -> {
            try {
                Bitmap result = apps.loadIcon(entry);
                if (result != null) ui.post(() -> {
                    if (!isDestroyed()) image.setImageBitmap(result);
                });
            } catch (RuntimeException unavailable) { /* Removed during icon loading. */ }
        });
        return image;
    }

    private void chooseGroup(String key) {
        LinearLayout body = menu(getString(R.string.to_folder));
        for (String candidate : order.home) {
            if (candidate.equals(key)) continue;
            HomeOrder.Folder f = order.folders.get(candidate);
            Apps.Entry e = installed.get(candidate);
            if (f != null) choice(body,f.name,() -> {
                order.add(f,key);
                saveOrder();
                goHome();
                openFolder(f.id);
            });
            else if (e != null && order.home.contains(key))
                choice(body,getString(R.string.group_with,e.name),() -> {
                    order.drop(key,candidate,getString(R.string.folder));
                    saveOrder();
                    goHome();
                    HomeOrder.Folder created = order.container(key);
                    if (created != null) openFolder(created.id);
                });
        }
    }

    /** The same grid ratios shown by the picker are used by DesktopGrid. */
    private View folderSizeGlyph(HomeOrder.FolderSize size, boolean selected) {
        return new View(this) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                float unit = Math.min(getWidth()/4.65f, getHeight()/2.65f);
                float left = (getWidth()-unit*size.width)/2f;
                float top = (getHeight()-unit*size.height)/2f;
                paint.setColor(selected ? 0x65ffffff : 0x32ffffff);
                canvas.drawRoundRect(left-unit*.22f,top-unit*.22f,
                        getWidth()-left+unit*.22f,getHeight()-top+unit*.22f,
                        unit*.42f,unit*.42f,paint);
                paint.setColor(selected ? Color.WHITE : 0xd9ffffff);
                for (int y=0;y<size.height;y++) for (int x=0;x<size.width;x++) {
                    float cx=left+(x+.5f)*unit, cy=top+(y+.5f)*unit, r=.32f*unit;
                    canvas.drawRoundRect(cx-r,cy-r,cx+r,cy+r,r*.55f,r*.55f,paint);
                }
            }
        };
    }

    private void folderSizePicker(LinearLayout body, HomeOrder.Folder f) {
        TextView heading = text(getString(R.string.folder_size),14,true);
        heading.setPadding(dp(12),dp(10),dp(12),dp(8));
        body.addView(heading,MATCH,WRAP);
        LinearLayout choices = row(true);
        choices.setGravity(Gravity.CENTER);
        for (HomeOrder.FolderSize size : HomeOrder.FolderSize.values()) {
            boolean selected = f.size == size;
            LinearLayout option = row(false);
            option.setGravity(Gravity.CENTER);
            option.setSelected(selected);
            option.setFocusable(true);
            option.setContentDescription(getString(R.string.folder_size_option,size.label()));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(selected ? 0x49ffffff : 0x18ffffff);
            bg.setCornerRadius(dp(16));
            if (selected) bg.setStroke(dp(1.5f),0xf0ffffff);
            option.setBackground(bg);
            option.setPadding(dp(2),dp(8),dp(2),dp(8));
            option.addView(folderSizeGlyph(size,selected),MATCH,dp(33));
            TextView label = text(size.label(),13,selected);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,TypedValue.COMPLEX_UNIT_SP);
            option.addView(label,MATCH,dp(23));
            HomeMotion.feedback(option);
            option.setOnClickListener(v -> {
                HomeOrder.Folder current = order.folders.get(f.id);
                sheet.dismiss();
                if (current == null || current.size == size) return;
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                current.size = size;
                saveOrder();
            });
            LinearLayout.LayoutParams p = lp(0,WRAP,1);
            p.setMargins(dp(2),0,dp(2),dp(6));
            choices.addView(option,p);
        }
        body.addView(choices,MATCH,WRAP);
    }

    private void folderOptions(HomeOrder.Folder f) {
        if (f == null) return;
        LinearLayout body = menu(f.name);
        choice(body,R.string.open_folder,() -> openFolder(f.id));
        choice(body,R.string.rename,() -> rename(f));
        folderSizePicker(body,f);
        choice(body,R.string.folder_add,() -> chooseMember(f));
        choice(body,R.string.unpack,() -> {
            order.unpack(f);
            saveOrder();
        });
    }

    private void rename(HomeOrder.Folder f) {
        if (sheet != null) sheet.dismiss();
        openFolderId = null;
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        name.setText(f.name);
        name.selectAll();
        name.setHint(R.string.folder);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        int pad = dp(20);
        FrameLayout panel = new FrameLayout(this);
        panel.setPadding(pad,dp(12),pad,0);
        panel.addView(name,MATCH,WRAP);
        AlertDialog prompt = new AlertDialog.Builder(this).setTitle(R.string.rename)
                .setView(panel).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,i) -> {
                    f.rename(name.getText().toString());
                    saveOrder();
                }).create();
        sheet = prompt;
        name.setOnEditorActionListener((v,a,e) -> {
            if (a != EditorInfo.IME_ACTION_DONE) return false;
            prompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        prompt.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        prompt.show();
        name.requestFocus();
    }

    private void chooseMember(HomeOrder.Folder f) {
        LinearLayout body = menu(getString(R.string.folder_add));
        int available = 0;
        for (Apps.Entry e : installed.values()) {
            if (order.container(e.key) != null || order.dock.contains(e.key)) continue;
            available++;
            choice(body,e.name,() -> {
                order.add(f,e.key);
                saveOrder();
                openFolder(f.id);
            });
        }
        if (available == 0) body.addView(text(getString(R.string.no_more),15,false),MATCH,WRAP);
    }

    private void extract(HomeOrder.Folder f, String key) {
        order.extract(f,key);
        saveOrder();
        goHome();
    }

    private void openFolder(String id) {
        HomeOrder.Folder f = order.folders.get(id);
        if (f == null) return;
        LinearLayout body = menu(f.name);
        glass(body,30,false);
        motion.enter(body,16,.91f,340);
        openFolderId = id;
        Window w = sheet.getWindow();
        w.setGravity(Gravity.CENTER);
        w.setDimAmount(.46f);
        w.setLayout(Math.min(Math.max(dp(210),width-2*side-dp(40)),dp(404)),WRAP);
        TextView title = (TextView)body.getChildAt(0);
        title.setGravity(Gravity.CENTER);
        title.setTextSize(24);
        title.setOnClickListener(v -> rename(f));
        title.setOnLongClickListener(v -> { folderOptions(f); return true; });
        LinearLayout strip = null;
        int n = 0;
        for (String key : f.members) {
            Apps.Entry e = installed.get(key);
            if (e == null) continue;
            if (n++%3 == 0) {
                strip = row(true);
                body.addView(strip,MATCH,WRAP);
            }
            Cell icon = new Cell(false);
            icon.bind(e);
            icon.label.setVisibility(View.VISIBLE);
            icon.setOnClickListener(v -> startApp(e,icon.icon));
            icon.setOnLongClickListener(v -> {
                if (icon.touching) {
                    icon.primed = true;
                    icon.getParent().requestDisallowInterceptTouchEvent(true);
                    HomeMotion.scale(icon,1.08f);
                } else options(e);
                return true;
            });
            icon.setOnDragListener((target,event) -> {
                if (!(event.getLocalState() instanceof Cell)) return false;
                Cell source = (Cell)event.getLocalState();
                if (!f.members.contains(source.pinKey)) return false;
                switch (event.getAction()) {
                    case DragEvent.ACTION_DRAG_ENTERED:
                        if (source != target) HomeMotion.scale(target,.88f);
                        break;
                    case DragEvent.ACTION_DRAG_EXITED:
                    case DragEvent.ACTION_DRAG_ENDED:
                        HomeMotion.settle(target);
                        break;
                    case DragEvent.ACTION_DROP:
                        dragging = false;
                        source.setAlpha(1f);
                        if (source != target) {
                            order.reorder(f,source.pinKey,key);
                            ui.post(() -> {
                                if (isDestroyed() || isFinishing()) return;
                                saveOrder();
                                if (started) openFolder(f.id);
                            });
                        }
                        break;
                }
                return true;
            });
            strip.addView(icon,lp(0,WRAP,1));
        }
        if (strip != null) while (strip.getChildCount()<3)
            strip.addView(new Space(this),lp(0,WRAP,1));
        LinearLayout actions = row(true);
        LinearLayout.LayoutParams footer = lp(MATCH,dp(46),0);
        footer.topMargin = dp(13);
        TextView add = text(getString(R.string.folder_add),14,true);
        TextView edit = text(getString(R.string.folder_edit),14,true);
        for (TextView button : new TextView[]{add,edit}) {
            button.setGravity(Gravity.CENTER);
            glass(button,23,false);
            HomeMotion.feedback(button);
            LinearLayout.LayoutParams p = lp(0,MATCH,1);
            p.setMargins(dp(4),0,dp(4),0);
            actions.addView(button,p);
        }
        add.setOnClickListener(v -> chooseMember(f));
        edit.setOnClickListener(v -> folderOptions(f));
        // Long-press then drag out of the grid onto the footer. The alternative
        // via a long-press menu is also available to keyboard and TalkBack users.
        TextView out = text(getString(R.string.extract),15,true);
        out.setGravity(Gravity.CENTER);
        out.setVisibility(View.INVISIBLE);
        glass(out,23,false);
        FrameLayout tray = new FrameLayout(this);
        tray.addView(actions,MATCH,MATCH);
        tray.addView(out,MATCH,MATCH);
        body.addView(tray,footer);
        tray.setOnDragListener((v,event) -> {
            if (!(event.getLocalState() instanceof Cell)) return false;
            Cell source = (Cell)event.getLocalState();
            if (!f.members.contains(source.pinKey)) return false;
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    actions.setVisibility(View.INVISIBLE);
                    out.setVisibility(View.VISIBLE);
                    break;
                case DragEvent.ACTION_DRAG_ENTERED:
                    HomeMotion.scale(out,1.05f);
                    break;
                case DragEvent.ACTION_DRAG_EXITED:
                    HomeMotion.settle(out);
                    break;
                case DragEvent.ACTION_DROP:
                    dragging = false;
                    source.setAlpha(1f);
                    ui.post(() -> extract(f,source.pinKey));
                    break;
                case DragEvent.ACTION_DRAG_ENDED:
                    dragging = false;
                    source.setAlpha(1f);
                    actions.setVisibility(View.VISIBLE);
                    out.setVisibility(View.INVISIBLE);
                    HomeMotion.settle(out);
                    break;
            }
            return true;
        });
    }

    private void buildDrawer() {
        drawer = row(false);
        drawer.setFocusableInTouchMode(true);
        drawer.setVisibility(View.GONE);
        root.addView(drawer,MATCH,MATCH);
        LinearLayout title = row(true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(getString(R.string.all_apps),25,true);
        label.setPadding(dp(5),0,0,0);
        title.addView(label,lp(0,WRAP,1));
        cancel = text("×",30,false);
        cancel.setContentDescription(getString(R.string.close));
        cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v -> goHome());
        title.addView(cancel,dp(48),dp(48));
        drawer.addView(title,MATCH,WRAP);
        search = new EditText(this);
        search.setTextColor(Color.WHITE);
        search.setTextSize(16);
        search.setHint(R.string.find);
        search.setHintTextColor(0xd0ffffff);
        search.setSingleLine(true);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.search,0,0,0);
        search.setCompoundDrawablePadding(dp(9));
        search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setOnEditorActionListener((v,action,event) -> {
            if (adapter.getCount()>0) startApp(adapter.getItem(0),
                    grid.getFirstVisiblePosition() == 0 ? grid.getChildAt(0) : null);
            return true;
        });
        LinearLayout.LayoutParams searchParams = lp(MATCH,dp(46),0);
        searchParams.setMargins(0,dp(12),0,dp(12));
        drawer.addView(search, searchParams);
        grid = new GridView(this);
        grid.setAdapter(adapter);
        grid.setNumColumns(columns);
        grid.setVerticalScrollBarEnabled(false);
        grid.setOnItemClickListener((parent,v,index,id) ->
                startApp(adapter.getItem(index), v instanceof Cell ? ((Cell)v).icon : v));
        grid.setOnItemLongClickListener((parent,v,index,id) -> {
            options(adapter.getItem(index));
            return true;
        });
        drawer.addView(grid,lp(MATCH,0,1));
        empty = text(getString(R.string.no_match),16,false);
        empty.setGravity(Gravity.CENTER);
        drawer.addView(empty,lp(MATCH,0,1));
        grid.setEmptyView(empty);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable s) { adapter.filter(s.toString()); }
        });
    }

    private final class DrawerAdapter extends BaseAdapter {
        private final ArrayList<Apps.Entry> visible = new ArrayList<>();
        void filter(String query) {
            String q = Apps.normalize(query.trim());
            visible.clear();
            for (Apps.Entry e : installed.values()) if (e.search.contains(q)) visible.add(e);
            notifyDataSetChanged();
            grid.setSelection(0);
        }
        public int getCount() { return visible.size(); }
        public Apps.Entry getItem(int position) { return visible.get(position); }
        public long getItemId(int position) { return position; }
        public View getView(int position, View recycled, ViewGroup parent) {
            Cell cell = recycled instanceof Cell ? (Cell)recycled : new Cell(false);
            cell.setFocusable(false);
            cell.bind(getItem(position));
            cell.label.setVisibility(View.VISIBLE);
            return cell;
        }
    }

    private void openDrawer(boolean focus) {
        if (open) return;
        open = true;
        root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        motion.drawer(true);
        if (focus) {
            search.requestFocus();
            search.post(() -> {
                if (open) getSystemService(InputMethodManager.class)
                        .showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);
            });
        } else drawer.requestFocus();
    }

    private void goHome() {
        if (sheet != null) sheet.dismiss();
        if (swapKey != null) {
            swapKey = null;
            displayPins();
        }
        if (!open) return;
        open = false;
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(),0);
        drawer.requestFocus();
        motion.drawer(false);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        light.touch(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            consumed = false;
            swipe = downY > top && downY < height-bottom && swapKey == null;
            fromTop = open ? !grid.canScrollVertically(-1) : !scroll.canScrollVertically(-1);
            fromBottom = !scroll.canScrollVertically(1);
        }
        if (consumed) return true;
        if (e.getPointerCount()>1 || dragging || stack.swiping() ||
                e.getEventTime()-e.getDownTime()>420) swipe = false;
        if (swipe && action == MotionEvent.ACTION_MOVE) {
            float dy = e.getY()-downY;
            if (Math.abs(dy) > dp(46) && Math.abs(dy) > Math.abs(e.getX()-downX)*1.5f &&
                    ((dy>0 && fromTop) || (dy<0 && !open && fromBottom))) {
                consumed = true;
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                light.touch(cancel);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                if (open) goHome();
                else if (dy>0) center();
                else openDrawer(false);
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private void center() {
        root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        Intent intent=new Intent().setClassName(STUDIO,STUDIO+".ControlActivity");
        // Project only launcher icon colors onto the wallpaper. No screen capture, labels or external data.
        if(glassEnabled&&lens!=null&&root.getWidth()>0&&root.getHeight()>0){
            int rw=root.getWidth(),rh=root.getHeight();
            float k=192f/Math.max(rw,rh);
            int w=Math.max(1,Math.round(rw*k)),h=Math.max(1,Math.round(rh*k));
            Bitmap field=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(field);
            Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
            float scale=Math.max(w/(float)lens.getWidth(),h/(float)lens.getHeight());
            float x=(w-scale*lens.getWidth())/2,y=(h-scale*lens.getHeight())/2;
            canvas.drawBitmap(lens,null,new RectF(x,y,w-x,h-y),paint);
            canvas.scale(w/(float)rw,h/(float)rh);
            iconColors(pins,canvas,paint);
            iconColors(dock,canvas,paint);
            // Diffuse before crossing the process boundary. Only aggregate colours leave Home.
            Bitmap blurred=SoftGlass.Scene.diffuse(field,9);
            int[] rgb=new int[w*h];
            blurred.getPixels(rgb,0,w,0,0,w,h);
            intent.putExtra("org.vos.ambient",rgb);
            intent.putExtra("org.vos.ambientWidth",w);
        }
        launch(intent);
    }
    private void iconColors(View v,Canvas canvas,Paint paint){
        if(!v.isShown())return;
        if(v instanceof Cell && ((Cell)v).entry!=null){
            Cell cell=(Cell)v;
            swatch(cell.icon,cell.entry,canvas,paint);
        }else if(v instanceof ImageView && v.getTag() instanceof Apps.Entry){
            swatch(v,(Apps.Entry)v.getTag(),canvas,paint);
        }else if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)iconColors(group.getChildAt(i),canvas,paint);
        }
    }
    private void swatch(View image,Apps.Entry entry,Canvas canvas,Paint paint){
        Bitmap icon=apps.cached(entry);
        Rect frame=new Rect();
        if(icon==null||icon.isRecycled()||!image.getGlobalVisibleRect(frame))return;
        // White adaptive backgrounds otherwise drown out small coloured foregrounds in a blur.
        float sum=0,r=0,g=0,b=0;
        for(int i=1;i<12;i++)for(int j=1;j<12;j++){
            int c=icon.getPixel(icon.getWidth()*i/12,icon.getHeight()*j/12);
            int cr=Color.red(c),cg=Color.green(c),cb=Color.blue(c);
            float saturation=(Math.max(cr,Math.max(cg,cb))-Math.min(cr,Math.min(cg,cb)))/255f;
            float weight=(.035f+saturation*saturation)*Color.alpha(c);
            r+=cr*weight;g+=cg*weight;b+=cb*weight;sum+=weight;
        }
        if(sum<1)return;
        float radius=.51f*Math.min(frame.width(),frame.height());
        paint.setColor(Color.rgb((int)(r/sum),(int)(g/sum),(int)(b/sum)));
        canvas.drawCircle(frame.exactCenterX(),frame.exactCenterY(),radius,paint);
    }
    private void launch(Intent intent) {
        try { startActivity(intent); }
        catch (RuntimeException unavailable) { message(R.string.unavailable); }
    }
    private void startApp(Apps.Entry app, View source) {
        try {
            Rect bounds = new Rect();
            if (source == null || !source.getGlobalVisibleRect(bounds)) bounds = null;
            launcher.startMainActivity(app.component,app.info.getUser(),bounds,
                    HomeMotion.launchOptions(source));
            goHome();
        } catch (RuntimeException gone) {
            message(R.string.unavailable);
            reload();
        }
    }
    private void message(int message) {
        Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
    }

    private LinearLayout menu(String title) {
        if (sheet != null) sheet.dismiss();
        openFolderId = null;
        Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
        sheet = dialog;
        dialog.setCanceledOnTouchOutside(true);
        ScrollView container = new ScrollView(this);
        LinearLayout body = row(false);
        body.setPadding(dp(17),dp(23),dp(17),dp(19));
        glass(body,30,false);
        TextView heading = text(title,21,true);
        heading.setPadding(dp(12),0,dp(12),dp(12));
        body.addView(heading,MATCH,WRAP);
        container.addView(body,MATCH,WRAP);
        dialog.setContentView(container);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(.3f);
        WindowManager.LayoutParams attr = window.getAttributes();
        attr.y = dp(12);
        window.setAttributes(attr);
        dialog.show();
        window.setLayout(Math.min(width-dp(22),dp(480)),WRAP);
        motion.enter(body, 19, .964f, 345);
        return body;
    }

    private void choice(LinearLayout body, int name, Runnable action) {
        choice(body,getString(name),action);
    }
    private void choice(LinearLayout body, String label, Runnable action) {
        TextView item = text(label,16,false);
        item.setPadding(dp(12),dp(13),dp(12),dp(13));
        item.setMinHeight(dp(48));
        item.setBackgroundResource(android.R.drawable.list_selector_background);
        item.setOnClickListener(v -> {
            sheet.dismiss();
            action.run();
        });
        body.addView(item,MATCH,WRAP);
    }

    private void saveIcons(IconStyle value) {
        icons=value;
        prefs.edit().putInt("iconScale",value.scale).putInt("iconShape",value.shape)
                .putBoolean("labels",value.labels).apply();
        apps.setShape(value.shape);
        displayPins();
        adapter.notifyDataSetChanged();
        motion.enter(pins,6,.975f,285);
        motion.enter(dock,7,.965f,310);
    }

    private void editIcons(IconStyle start) {
        iconEditor=new IconEditor(start);
    }

    /** Preview three real app icons without mutating the desktop cache. */
    private final class IconEditor {
        final Dialog owner;
        final LinearLayout body;
        final ArrayList<Apps.Entry> examples=new ArrayList<>();
        final ImageView[] images=new ImageView[3];
        final TextView[] captions=new TextView[3];
        final LinearLayout[] shapes=new LinearLayout[4];
        final Bitmap[][] rendered=new Bitmap[4][3];
        final boolean[] requested=new boolean[4];
        final SeekBar slider=new SeekBar(HomeActivity.this);
        final Switch labels=new Switch(HomeActivity.this);
        final TextView percent=text("",16,true);
        int selected;

        IconEditor(IconStyle start) {
            body=menu(getString(R.string.icon_style));
            owner=sheet;
            owner.setOnDismissListener(d -> { if (iconEditor==this) iconEditor=null; });
            for (String key : order.home) addExample(installed.get(key));
            for (String key : order.dock) addExample(installed.get(key));
            for (Apps.Entry app : installed.values()) {
                if (examples.size()==3) break;
                addExample(app);
            }
            preview();
            LinearLayout labelRow=row(true);
            labelRow.setGravity(Gravity.CENTER_VERTICAL);
            labelRow.setPadding(dp(9),dp(17),dp(9),0);
            labelRow.addView(text(getString(R.string.icon_size),16,true),lp(0,WRAP,1));
            percent.setTypeface(Typeface.MONOSPACE);
            labelRow.addView(percent,WRAP,WRAP);
            body.addView(labelRow,MATCH,WRAP);
            slider.setMin(IconStyle.MIN);
            slider.setMax(IconStyle.MAX);
            slider.setContentDescription(getString(R.string.icon_size));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s,int progress,boolean user) { updatePreview(); }
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) {}
            });
            body.addView(slider,MATCH,dp(48));
            TextView subtitle=text(getString(R.string.icon_shape),16,true);
            subtitle.setPadding(dp(9),dp(4),dp(9),dp(12));
            body.addView(subtitle,MATCH,WRAP);
            LinearLayout options=row(true);
            int[] names={R.string.shape_auto,R.string.shape_circle,R.string.shape_squircle,R.string.shape_square};
            for (int i=0;i<names.length;i++) {
                int index=i;
                LinearLayout item=shapes[i]=row(false);
                item.setGravity(Gravity.CENTER);
                item.setFocusable(true);
                item.setContentDescription(getString(i==IconStyle.SQUARE?R.string.shape_square_full:names[i]));
                item.setPadding(dp(2),dp(8),dp(2),dp(6));
                View glyph=new View(HomeActivity.this) {
                    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                    Path outline;
                    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
                        outline=Apps.mask(Math.min(w,h)-dp(5),index,appearance);
                    }
                    @Override protected void onDraw(Canvas c) {
                        if (outline==null) return;
                        c.save();
                        c.translate(dp(5)*.5f,dp(5)*.5f);
                        paint.setColor(Color.WHITE);
                        c.drawPath(outline,paint);
                        c.restore();
                        if (index==IconStyle.AUTO) {
                            paint.setColor(0xff26304a);
                            paint.setTextSize(getHeight()*.49f);
                            paint.setTypeface(Typeface.DEFAULT_BOLD);
                            paint.setTextAlign(Paint.Align.CENTER);
                            c.drawText("A",getWidth()*.5f,getHeight()*.67f,paint);
                        }
                    }
                };
                item.addView(glyph,dp(35),dp(35));
                TextView name=text(getString(names[i]),12,false);
                name.setGravity(Gravity.CENTER);
                name.setSingleLine(true);
                name.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,TypedValue.COMPLEX_UNIT_SP);
                item.addView(name,MATCH,dp(24));
                HomeMotion.feedback(item);
                item.setOnClickListener(v -> {
                    if (index==selected) return;
                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    choose(index);
                });
                LinearLayout.LayoutParams slot=lp(0,WRAP,1);
                slot.setMargins(dp(2),0,dp(2),0);
                options.addView(item,slot);
            }
            body.addView(options,MATCH,WRAP);
            labels.setText(R.string.home_labels);
            labels.setTextColor(Color.WHITE);
            labels.setTextSize(15);
            labels.setPadding(dp(9),dp(14),dp(9),dp(14));
            labels.setSwitchPadding(dp(10));
            labels.setMinHeight(dp(64));
            labels.setOnCheckedChangeListener((button,checked) -> updatePreview());
            body.addView(labels,MATCH,WRAP);
            LinearLayout actions=row(true);
            for (int i=0;i<2;i++) {
                boolean save=i==1;
                TextView action=text(getString(save?R.string.apply_icons:R.string.reset_action),15,true);
                action.setGravity(Gravity.CENTER);
                action.setPadding(dp(6),0,dp(6),0);
                action.setTextColor(save?0xff152035:Color.WHITE);
                action.setBackground(frame(save?0xf9ffffff:0x24ffffff,25,false));
                HomeMotion.feedback(action);
                action.setOnClickListener(v -> {
                    if (save) {
                        owner.dismiss();
                        saveIcons(current());
                    } else {
                        set(IconStyle.defaults());
                        v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    }
                });
                LinearLayout.LayoutParams slot=lp(0,dp(50),1);
                slot.setMargins(dp(4),0,dp(4),0);
                actions.addView(action,slot);
            }
            body.addView(actions,MATCH,WRAP);
            set(start);
        }

        private void addExample(Apps.Entry e) {
            if (e!=null && examples.size()<3 && !examples.contains(e)) examples.add(e);
        }

        private GradientDrawable frame(int fill,int radius,boolean border) {
            GradientDrawable shape=new GradientDrawable();
            shape.setColor(fill);
            shape.setCornerRadius(dp(radius));
            if (border) shape.setStroke(dp(1.5f),0xdcffffff);
            return shape;
        }

        private void preview() {
            LinearLayout sample=row(true);
            sample.setPadding(dp(5),dp(14),dp(5),dp(12));
            GradientDrawable backdrop=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{IconStyle.PANELS[appearance],(accent&0xffffff)|0x8c000000,0x99061129});
            backdrop.setCornerRadius(dp(22));
            backdrop.setStroke(dp(1),0x38ffffff);
            sample.setBackground(backdrop);
            for (int i=0;i<examples.size();i++) {
                Apps.Entry e=examples.get(i);
                LinearLayout column=row(false);
                FrameLayout box=new FrameLayout(HomeActivity.this);
                ImageView image=images[i]=new ImageView(HomeActivity.this);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setContentDescription(e.name);
                box.addView(image,new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.CENTER));
                column.addView(box,MATCH,dp(65));
                TextView label=captions[i]=text(e.name,12,false);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                label.setPadding(dp(2),0,dp(2),0);
                shadow(label);
                column.addView(label,MATCH,dp(24));
                sample.addView(column,lp(0,WRAP,1));
            }
            body.addView(sample,MATCH,WRAP);
        }

        private void set(IconStyle style) {
            slider.setProgress(style.scale);
            labels.setChecked(style.labels);
            updatePreview();
            choose(style.shape);
        }

        IconStyle current() {
            return new IconStyle(slider.getProgress(),selected,labels.isChecked());
        }

        private void updatePreview() {
            int value=slider.getProgress();
            percent.setText(value+" %");
            slider.setStateDescription(percent.getText());
            int size=iconSize(columns,false,value);
            for (int i=0;i<examples.size();i++) {
                ViewGroup.LayoutParams lp=images[i].getLayoutParams();
                lp.width=lp.height=size;
                images[i].setLayoutParams(lp);
                captions[i].setVisibility(labels.isChecked()?View.VISIBLE:View.INVISIBLE);
            }
        }

        private void choose(int shape) {
            selected=shape;
            for (int i=0;i<shapes.length;i++) {
                boolean active=i==shape;
                shapes[i].setSelected(active);
                shapes[i].setBackground(frame(active?0x42ffffff:0x18ffffff,16,active));
            }
            for (int i=0;i<examples.size();i++) {
                int index=i;
                Apps.Entry app=examples.get(i);
                if (shape==icons.shape && rendered[shape][i]==null) rendered[shape][i]=apps.cached(app);
                if (rendered[shape][i]!=null) {
                    images[i].setImageBitmap(rendered[shape][i]);
                    continue;
                }
                if (requested[shape] || worker.isShutdown()) continue;
                worker.execute(() -> {
                    Bitmap icon;
                    try { icon=apps.renderIcon(app,shape); }
                    catch (RuntimeException removed) { return; }
                    ui.post(() -> {
                        if (!owner.isShowing() || icon==null) return;
                        rendered[shape][index]=icon;
                        if (selected==shape) images[index].setImageBitmap(icon);
                    });
                });
            }
            requested[shape]=true;
        }
    }

    private boolean customize(View unused) {
        LinearLayout menu = menu(getString(R.string.custom));
        TextView hint = text(getString(R.string.hint),14,false);
        hint.setTextColor(0xceffffff);
        hint.setPadding(dp(12),0,dp(12),dp(10));
        menu.addView(hint,MATCH,WRAP);
        Switch widgets=new Switch(this);
        widgets.setText(R.string.widget_stack);
        widgets.setTextColor(Color.WHITE);
        widgets.setTextSize(16);
        widgets.setMinHeight(dp(50));
        widgets.setPadding(dp(12),dp(8),dp(12),dp(8));
        widgets.setSwitchPadding(dp(8));
        widgets.setChecked(prefs.getBoolean("widgetStack",false));
        widgets.setOnCheckedChangeListener((button,enabled) -> {
            prefs.edit().putBoolean("widgetStack",enabled).apply();
            sheet.dismiss();
            stack.setVisibility(enabled?View.VISIBLE:View.GONE);
            resize();
            if (enabled) {
                scroll.scrollTo(0,0);
                motion.enter(stack,9,.926f,365);
                message(R.string.widget_hint);
            }
        });
        menu.addView(widgets,MATCH,WRAP);
        choice(menu,R.string.icon_style,() -> editIcons(icons));
        choice(menu,R.string.themes,() -> launch(new Intent().setClassName(STUDIO,STUDIO+".StudioActivity")));
        choice(menu,R.string.wallpaper,() -> launch(new Intent(Intent.ACTION_SET_WALLPAPER)));
        boolean labels = icons.labels, clock = prefs.getBoolean("clock",true);
        choice(menu, labels?R.string.hide_labels:R.string.show_labels,() ->
                saveIcons(new IconStyle(icons.scale,icons.shape,!labels)));
        choice(menu, clock?R.string.hide_clock:R.string.show_clock,() -> {
            prefs.edit().putBoolean("clock",!clock).apply();
            resize();
        });
        choice(menu,R.string.clock_design,this::editClock);
        boolean docked=prefs.getBoolean("dockGlass",false);
        choice(menu,docked?R.string.dock_clear:R.string.dock_glass,()->{
            prefs.edit().putBoolean("dockGlass",!docked).apply();
            refreshGlass();
        });
        choice(menu,R.string.center,this::center);
        choice(menu,R.string.settings,() -> launch(new Intent(Settings.ACTION_SETTINGS)));
        choice(menu,R.string.reset,() -> new AlertDialog.Builder(this)
                .setMessage(R.string.reset_confirm)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.reset_action,(d,which) -> {
                    prefs.edit().remove("home").remove("dock").remove("folders").apply();
                    order.folders.clear();
                    Apps.defaults(order,installed,columns);
                    displayPins();
                }).show());
        return true;
    }

    private void options(Apps.Entry entry) {
        String key = entry.key;
        boolean inDock = order.dock.contains(key), inHome = order.home.contains(key);
        LinearLayout menu = menu(entry.name);
        HomeOrder.Folder old = order.container(key);
        if (old != null) choice(menu,R.string.extract,() -> extract(old,key));
        else if (!inHome) choice(menu,R.string.add_home,() -> pin(key,false));
        if (inHome && order.home.size()>1) choice(menu,R.string.group,() -> chooseGroup(key));
        if (!inHome && !order.folders.isEmpty() && old == null)
            choice(menu,R.string.to_folder,() -> chooseGroup(key));
        if (!inDock) choice(menu,R.string.add_dock,() -> pin(key,true));
        if (inHome || inDock) {
            choice(menu,R.string.swap,() -> {
                goHome();
                swapKey = key;
                displayPins();
                message(R.string.swap_hint);
            });
            choice(menu,R.string.remove,() -> {
                order.remove(key);
                saveOrder();
            });
        }
        choice(menu,R.string.details,() -> {
            try { launcher.startAppDetailsActivity(entry.component,entry.info.getUser(),null,null); }
            catch (RuntimeException unavailable) { message(R.string.unavailable); }
        });
    }

    private void pin(String key, boolean inDock) {
        List<String> target = order.list(inDock);
        if (!inDock || target.size() < HomeOrder.DOCK_LIMIT) {
            order.pin(key,inDock,null);
            saveOrder();
            goHome();
            return;
        }
        LinearLayout menu = menu(getString(inDock?R.string.choose_dock:R.string.choose_home));
        for (String current : target) {
            Apps.Entry e = installed.get(current);
            if (e == null) continue;
            choice(menu,e.name,() -> {
                order.pin(key,inDock,current);
                saveOrder();
                goHome();
            });
        }
    }
}
