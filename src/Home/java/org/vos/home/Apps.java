package org.vos.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.LruCache;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class Apps {
    static final class Entry {
        final LauncherActivityInfo info;
        final ComponentName component;
        final String key, name, search;
        final boolean primary;

        Entry(LauncherActivityInfo info, long serial) {
            this.info = info;
            component = info.getComponentName();
            key = serial + "@" + component.flattenToShortString();
            primary = info.getUser().equals(Process.myUserHandle());
            CharSequence label = info.getLabel();
            name = label == null ? component.getPackageName() : label.toString().trim();
            search = normalize(name + " " + component.getPackageName());
        }
    }

    static String normalize(String text) {
        return text.toLowerCase(Locale.getDefault()).replace('ё', 'е');
    }

    private final Context context;
    private final int size;
    private final LauncherApps apps;
    private final UserManager users;
    private final LruCache<String, Bitmap> icons = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };

    Apps(Context context, int size) {
        this.context = context.getApplicationContext();
        this.size = size;
        apps = context.getSystemService(LauncherApps.class);
        users = context.getSystemService(UserManager.class);
    }

    LinkedHashMap<String, Entry> scan() {
        ArrayList<Entry> found = new ArrayList<>();
        for (UserHandle profile : apps.getProfiles()) {
            try {
                long serial = users.getSerialNumberForUser(profile);
                if (serial < 0) continue;
                for (LauncherActivityInfo info : apps.getActivityList(null, profile)) {
                    if (info.getComponentName().getPackageName().equals(context.getPackageName())) continue;
                    try { found.add(new Entry(info, serial)); }
                    catch (RuntimeException removed) { /* Package disappeared during the scan. */ }
                }
            } catch (RuntimeException unavailable) { /* Locked or suspended profile. */ }
        }
        Collator order = Collator.getInstance();
        found.sort((a,b) -> order.compare(a.name, b.name));
        LinkedHashMap<String, Entry> result = new LinkedHashMap<>();
        for (Entry entry : found) result.put(entry.key, entry);
        return result;
    }

    // Choose only apps present on this build. No placeholders, ads or store links.
    static void defaults(HomeOrder order, LinkedHashMap<String, Entry> found, int columns) {
        order.home.clear();
        order.dock.clear();
        String[][] preferredDock = {
            {"com.android.dialer", "com.google.android.dialer"},
            {"com.android.messaging", "com.google.android.apps.messaging", "com.android.mms"},
            {"org.lineageos.jelly", "com.android.browser", "com.android.chrome", "org.mozilla.firefox"},
            {"org.lineageos.aperture", "com.android.camera2", "com.google.android.GoogleCamera"}
        };
        String[][] preferredHome = {
            {"org.vos.studio"},
            {"org.lineageos.glimpse","com.android.gallery3d","com.google.android.apps.photos"},
            {"com.android.contacts","com.google.android.contacts"},
            {"com.android.settings"},
            {"com.android.calendar","org.lineageos.etar","com.google.android.calendar"},
            {"com.android.deskclock","com.google.android.deskclock"},
            {"com.android.calculator2","com.google.android.calculator","com.android.calculator"},
            {"com.android.documentsui","com.google.android.documentsui"},
            {"org.lineageos.eleven","com.android.music"},
            {"org.lineageos.recorder","com.android.soundrecorder"},
            {"org.lineageos.audiofx"},
            {"org.lineageos.etar"}
        };
        Set<String> used = new HashSet<>();
        prefer(order.dock, preferredDock, found, used);
        // Some GSIs omit the phone, SMS or browser apps. Fill these gaps with
        // useful installed alternatives and keep Studio on the desktop.
        if (order.dock.size() < HomeOrder.DOCK_LIMIT) {
            for (int i : new int[]{2, 1, 7, 6, 5, 3}) {
                if (order.dock.size() >= HomeOrder.DOCK_LIMIT) break;
                prefer(order.dock, new String[][]{preferredHome[i]}, found, used);
            }
        }
        prefer(order.home, preferredHome, found, used);
        // No carrier or third-party shortcuts unless the user chooses one.
        while (order.home.size() > columns*2) order.home.remove(order.home.size()-1);
    }

    private static void prefer(List<String> target, String[][] choices,
            LinkedHashMap<String, Entry> found, Set<String> used) {
        for (String[] row : choices) {
            outer: for (String name : row) for (Entry e : found.values()) {
                // Studio also exposes the DSU tool. Keep Themes as the default desktop shortcut.
                if (name.equals("org.vos.studio") &&
                        !e.component.getClassName().equals("org.vos.studio.StudioActivity")) continue;
                if (e.primary && e.component.getPackageName().equals(name) && used.add(name)) {
                    target.add(e.key);
                    break outer;
                }
            }
        }
    }

    private volatile IconPalette palette;
    private volatile int look, shape, revision;
    synchronized void setShape(int value) {
        if (shape==value) return;
        shape=value;
        clearCache();
    }
    synchronized boolean updatePalette(int style,boolean enabled,int mode) {
        int seed=IconStyle.SEEDS[style];
        try {
            String saved=android.provider.Settings.Secure.getString(context.getContentResolver(),"vos_accent");
            if(saved!=null&&saved.matches("#[a-fA-F0-9]{6}"))seed=Color.parseColor(saved);
        } catch(SecurityException ignored) {}
        if(mode==2)seed=0xff888888;
        boolean night=mode==2||context.getResources().getConfiguration().isNightModeActive();
        IconPalette prev=palette;
        if(look==mode && (enabled?(prev!=null&&prev.seed==seed&&prev.night==night):prev==null))return false;
        look=mode;
        palette=enabled?new IconPalette(seed,night,mode):null;
        clearCache();
        return true;
    }
    synchronized void clearCache() { revision++;icons.evictAll(); }
    Bitmap cached(Entry entry) { return icons.get(entry.key); }

    Bitmap loadIcon(Entry entry) {
        while (!Thread.currentThread().isInterrupted()) {
            int rendering=revision;
            Bitmap cached=cached(entry);
            if (cached!=null) return cached;
            Bitmap image=renderIcon(entry,shape);
            synchronized(this) {
                if (rendering!=revision) continue;
                if(image!=null) icons.put(entry.key,image);
                return image;
            }
        }
        return null;
    }

    // The preview is intentionally independent of the cache used by the desktop.
    Bitmap renderIcon(Entry entry,int selected) {
        IconPalette rendering=palette;
        Drawable icon;
        try { icon = entry.info.getIcon(context.getResources().getDisplayMetrics().densityDpi); }
        catch (RuntimeException gone) { return null; }
        if (icon == null) return null;
        Bitmap image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        Path mask = mask(size,selected,look);
        canvas.save();
        canvas.clipPath(mask);
        // Adaptive layers use a 108 dp canvas with a 72 dp visible centre.
        if (icon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
            int extra = size/4;
            drawLayer(adaptive.getBackground(),canvas,-extra,size+extra);
            drawLayer(adaptive.getForeground(),canvas,-extra,size+extra);
        } else {
            canvas.drawColor(Color.WHITE);
            drawLayer(icon,canvas,size/10,size-size/10);
        }
        canvas.restore();
        if(rendering!=null)rendering.render(icon,image);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, size/75f));
        edge.setColor(0x35ffffff);
        canvas.drawPath(mask,edge);
        if (!entry.primary) {
            Drawable badged = context.getPackageManager().getUserBadgedIcon(
                    new BitmapDrawable(context.getResources(),image),entry.info.getUser());
            Bitmap output = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
            drawLayer(badged,new Canvas(output),0,size);
            image = output;
        }
        return image;
    }

    static Path mask(float s,int selected,int mode) {
        Path path=new Path();
        float h=s*.5f;
        IconStyle.Mask kind=IconStyle.mask(selected,mode);
        switch (kind) {
            case CUT: {
                float c=s*.21f;
                path.moveTo(c,0);path.lineTo(s-c,0);path.lineTo(s,c);path.lineTo(s,s-c);
                path.lineTo(s-c,s);path.lineTo(c,s);path.lineTo(0,s-c);path.lineTo(0,c);
                path.close();break;
            }
            case PIXEL: {
                float u=s/16;
                path.moveTo(2*u,0);path.lineTo(14*u,0);
                path.lineTo(14*u,u);path.lineTo(15*u,u);path.lineTo(15*u,2*u);
                path.lineTo(s,2*u);path.lineTo(s,14*u);path.lineTo(15*u,14*u);
                path.lineTo(15*u,15*u);path.lineTo(14*u,15*u);path.lineTo(14*u,s);
                path.lineTo(2*u,s);path.lineTo(2*u,15*u);path.lineTo(u,15*u);
                path.lineTo(u,14*u);path.lineTo(0,14*u);path.lineTo(0,2*u);
                path.lineTo(u,2*u);path.lineTo(u,u);path.lineTo(2*u,u);path.close();break;
            }
            case SQUIRCLE:
            case SILK: {
                float a=s*(kind==IconStyle.Mask.SILK?.155f:.063f);
                path.moveTo(h,0);path.cubicTo(s-a,0,s,a,s,h);
                path.cubicTo(s,s-a,s-a,s,h,s);
                path.cubicTo(a,s,0,s-a,0,h);
                path.cubicTo(0,a,a,0,h,0);path.close();break;
            }
            case ROUND: path.addCircle(h,h,h,Path.Direction.CW);break;
            default:
                float radius=s*(kind==IconStyle.Mask.EXPRESSIVE?.36f:
                        kind==IconStyle.Mask.PAPER?.135f:kind==IconStyle.Mask.SQUARE?.20f:.275f);
                path.addRoundRect(0,0,s,s,radius,radius,Path.Direction.CW);
        }
        return path;
    }

    private static void drawLayer(Drawable d, Canvas canvas, int start, int end) {
        if (d == null) return;
        d.setBounds(start,start,end,end);
        d.draw(canvas);
    }
}
