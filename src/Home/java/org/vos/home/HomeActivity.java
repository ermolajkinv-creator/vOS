package org.vos.home;

import android.app.Activity;
import org.vos.glass.SoftGlass;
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
    private static final String[] KEYS = {"vos_style","vos_glass","vos_columns","vos_accent","vos_themed_icons","vos_glass_enabled"};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HomeOrder order = new HomeOrder();
    private LinkedHashMap<String,Apps.Entry> installed = new LinkedHashMap<>();
    private final DrawerAdapter adapter = new DrawerAdapter();
    private SharedPreferences prefs;
    private Apps apps;
    private LauncherApps launcher;
    private FrameLayout root;
    private LinearLayout home, drawer, pins, dock, header, middle;
    private ScrollView scroll;
    private GridView grid;
    private EditText search;
    private TextView find, empty, cancel;
    private ImageView controls;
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
        if(panel&&!glassEnabled)v.setBackgroundColor(0xff172236);
        else if(panel)v.setBackground(new Glass(v,lens,Math.max(style,0),strength,dp(radius),true));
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
        apps = new Apps(this, dp(58));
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
        int next = setting(KEYS[0],0,0,4);
        int glass = setting(KEYS[1],75,0,100);
        int count = setting(KEYS[2],4,4,6);
        boolean colorsChanged = apps.updatePalette(next, setting("vos_themed_icons",1,0,1)==1);
        boolean enabled=setting("vos_glass_enabled",1,0,1)!=0;
        if (glassEnabled==enabled && !colorsChanged && style == next && glass == strength && columns == count) return;
        boolean reloadLens=enabled && (!glassEnabled||style!=next);
        glassEnabled=enabled;
        if(!enabled)lens=null;
        if (reloadLens) {
            lens = null;
            worker.execute(() -> {
                Bitmap result = Glass.lensSource(getApplicationContext(), next);
                ui.post(() -> {
                    if (!glassEnabled || style != next || isDestroyed()) return;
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
        if(glassEnabled)light.set(lens,strength);else light.solid();
        glass(dock, compact ? 25 : 31, false);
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
        header.setPadding(dp(15),dp(25),dp(12),dp(16));
        LinearLayout timeBox = row(false);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        clock.setLetterSpacing(-.063f);
        clock.setTextColor(Color.WHITE);
        clock.setIncludeFontPadding(false);
        clock.setSingleLine(true);
        clock.setAutoSizeTextTypeUniformWithConfiguration(43,83,1,TypedValue.COMPLEX_UNIT_DIP);
        clock.setGravity(Gravity.BOTTOM|Gravity.START);
        clock.setOnClickListener(v -> launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        clock.setOnLongClickListener(this::customize);
        shadow(clock);
        timeBox.addView(clock, MATCH, dp(94));
        TextClock date = new TextClock(this);
        String format = DateFormat.getBestDateTimePattern(Locale.getDefault(),"EEEEMMMMd");
        date.setFormat12Hour(format);
        date.setFormat24Hour(format);
        date.setSingleLine(true);
        date.setTextColor(Color.WHITE);
        date.setTextSize(15);
        date.setPadding(dp(4),dp(2),0,dp(7));
        date.setOnClickListener(v -> launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)));
        date.setOnLongClickListener(this::customize);
        shadow(date);
        timeBox.addView(date,MATCH,WRAP);
        header.addView(timeBox,lp(0,WRAP,1));
        controls = new ImageView(this);
        controls.setImageResource(R.drawable.sliders);
        controls.setScaleType(ImageView.ScaleType.CENTER);
        controls.setContentDescription(getString(R.string.center));
        controls.setOnClickListener(v -> center());
        header.addView(controls,dp(50),dp(50));
        middle.addView(header,MATCH,WRAP);
        middle.addView(new Space(this),lp(MATCH,0,1));
        pins = row(false);
        middle.addView(pins,MATCH,WRAP);
        find = text(getString(R.string.search),13,true);
        find.setGravity(Gravity.CENTER);
        find.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.search,0,0,0);
        find.setCompoundDrawablePadding(dp(5));
        find.setPadding(dp(14),0,dp(14),0);
        find.setOnClickListener(v -> {
            if (swapKey != null) goHome();
            else openDrawer(true);
        });
        LinearLayout.LayoutParams searchParams = lp(WRAP,dp(35),0);
        searchParams.topMargin = dp(7);
        searchParams.bottomMargin = dp(14);
        home.addView(find, searchParams);
        dock = row(true);
        dock.setGravity(Gravity.CENTER);
        home.addView(dock,MATCH,WRAP);
    }

    private int iconSize(int cells, boolean inDock) {
        int usable = width > 0 ? width : getResources().getDisplayMetrics().widthPixels;
        usable = Math.min(dp(520),usable-2*side-dp(32));
        int preferred = compact ? dp(43) : dp(inDock?55:54);
        return Math.max(dp(30),Math.min(preferred,usable/cells-dp(11)));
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
        DesktopGrid() { super(HomeActivity.this); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), lines = 0;
            line = iconSize(columns,false) + dp(compact ? 8 : 14);
            if (prefs.getBoolean("labels",true)) line += dp(9) + Math.round(
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,16,getResources().getDisplayMetrics()));
            for (int i=0; i<getChildCount(); i++) {
                View child = getChildAt(i);
                HomeOrder.Slot slot = (HomeOrder.Slot)child.getTag();
                int left = w*slot.x/columns, right = w*(slot.x+slot.span)/columns;
                child.measure(MeasureSpec.makeMeasureSpec(right-left,MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(line*slot.span,MeasureSpec.EXACTLY));
                lines = Math.max(lines,slot.y+slot.span);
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
            if (getParent() == null && !prefs.getBoolean("labels",true)) label.setVisibility(GONE);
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

    /** A compact folder shows a contact sheet. On a large folder the first
     * three cells are independent launch targets; the mini-grid opens the rest. */
    private void bindFolder(Cell cell, HomeOrder.Folder f) {
        cell.pinKey = f.id;
        cell.removeView(cell.icon);
        cell.label.setText(f.name);
        cell.label.setVisibility(prefs.getBoolean("labels",true) ? View.VISIBLE : View.GONE);
        cell.setContentDescription(f.name + ", " + getString(R.string.folder) + ", " + f.members.size());
        cell.setAlpha(swapKey != null && !swapKey.equals(f.id) ? .6f : 1f);
        LinearLayout tile = row(false);
        int size = iconSize(columns,false);
        glass(tile, f.large ? 26 : 15, false);
        int gutter = f.large ? dp(9) : size/10;
        tile.setPadding(gutter,gutter,gutter,gutter);
        LinearLayout.LayoutParams face = f.large ? lp(MATCH,0,1) : lp(size,size,0);
        if (f.large) face.setMargins(dp(6),0,dp(6),0);
        cell.addView(tile,0,face);
        if (!f.large) {
            mosaic(tile,f,0,f.members.size()<=4?2:3);
            return;
        }
        for (int i=0; i<2; i++) {
            LinearLayout strip = row(true);
            tile.addView(strip, lp(MATCH,0,1));
            for (int j=0; j<2; j++) {
                int index = i*2+j;
                if (index == 3) {
                    LinearLayout more = row(false);
                    more.setPadding(dp(6),dp(6),dp(6),dp(6));
                    if (f.members.size()>3) mosaic(more,f,3,2);
                    else {
                        ImageView symbol = new ImageView(this);
                        symbol.setImageResource(R.drawable.folder_open);
                        symbol.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                        more.addView(symbol,MATCH,MATCH);
                    }
                    strip.addView(more,lp(0,MATCH,1));
                } else if (index >= f.members.size()) strip.addView(new Space(this),lp(0,MATCH,1));
                else {
                    Apps.Entry entry = installed.get(f.members.get(index));
                    ImageView preview = mini(entry,dp(4));
                    if (entry != null && swapKey == null) {
                        preview.setContentDescription(entry.name);
                        preview.setOnClickListener(v -> startApp(entry,v));
                        preview.setOnLongClickListener(v -> { folderOptions(f); return true; });
                        HomeMotion.feedback(preview);
                    }
                    strip.addView(preview,lp(0,MATCH,1));
                }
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

    private void folderOptions(HomeOrder.Folder f) {
        if (f == null) return;
        LinearLayout body = menu(f.name);
        choice(body,R.string.open_folder,() -> openFolder(f.id));
        choice(body,R.string.rename,() -> rename(f));
        choice(body,f.large ? R.string.compact_folder : R.string.large_folder,() -> {
            f.large = !f.large;
            saveOrder();
        });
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
        if (e.getPointerCount()>1 || dragging || e.getEventTime()-e.getDownTime()>420) swipe = false;
        if (swipe && action == MotionEvent.ACTION_MOVE) {
            float dy = e.getY()-downY;
            if (Math.abs(dy) > dp(46) && Math.abs(dy) > Math.abs(e.getX()-downX)*1.5f &&
                    ((dy>0 && fromTop) || (dy<0 && !open && fromBottom))) {
                consumed = true;
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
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
        if(lens!=null && root.getWidth()>0 && root.getHeight()>0){
            Bitmap grid=Bitmap.createBitmap(72,160,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(grid);
            Paint p=new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(lens,null,new Rect(0,0,72,160),p);
            iconColors(pins,c,p);iconColors(dock,c,p);
            Bitmap diffuse=SoftGlass.Scene.diffuse(grid,4);
            int[] rgb=new int[72*160];
            diffuse.getPixels(rgb,0,72,0,0,72,160);
            intent.putExtra("org.vos.ambient",rgb);
        }
        launch(intent);
    }
    private void iconColors(View v,Canvas canvas,Paint paint){
        if(!v.isShown())return;
        if(v instanceof ImageView && v.getTag() instanceof Apps.Entry) {
            Bitmap thumb=apps.cached((Apps.Entry)v.getTag());
            if(thumb==null||thumb.isRecycled())return;
            int[] at=new int[2];v.getLocationInWindow(at);
            float left=72f*at[0]/root.getWidth(), top=160f*at[1]/root.getHeight();
            canvas.drawBitmap(thumb,null,new RectF(left,top,left+72f*v.getWidth()/root.getWidth(),
                    top+160f*v.getHeight()/root.getHeight()),paint);
        }else if(v instanceof Cell && ((Cell)v).entry!=null){
            Cell cell=(Cell)v;
            Bitmap icon=apps.cached(cell.entry);
            if(icon==null||icon.isRecycled())return;
            int[] pos=new int[2];cell.icon.getLocationInWindow(pos);
            float x=72f*(pos[0]+cell.icon.getWidth()/2f)/root.getWidth();
            float y=160f*(pos[1]+cell.icon.getHeight()/2f)/root.getHeight();
            canvas.drawBitmap(icon,null,new RectF(x-5,y-5,x+5,y+5),paint);
        }else if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)iconColors(g.getChildAt(i),canvas,paint);
        }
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

    private boolean customize(View unused) {
        LinearLayout menu = menu(getString(R.string.custom));
        TextView hint = text(getString(R.string.hint),14,false);
        hint.setTextColor(0xceffffff);
        hint.setPadding(dp(12),0,dp(12),dp(10));
        menu.addView(hint,MATCH,WRAP);
        choice(menu,R.string.themes,() -> launch(new Intent().setClassName(STUDIO,STUDIO+".StudioActivity")));
        choice(menu,R.string.wallpaper,() -> launch(new Intent(Intent.ACTION_SET_WALLPAPER)));
        boolean labels = prefs.getBoolean("labels",true), clock = prefs.getBoolean("clock",true);
        choice(menu, labels?R.string.hide_labels:R.string.show_labels,() -> {
            prefs.edit().putBoolean("labels",!labels).apply();
            displayPins();
        });
        choice(menu, clock?R.string.hide_clock:R.string.show_clock,() -> {
            prefs.edit().putBoolean("clock",!clock).apply();
            resize();
        });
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
