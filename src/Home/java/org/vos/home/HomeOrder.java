package org.vos.home;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A pin is in at most one place. Folders live on the desktop only. */
final class HomeOrder {
    static final int DOCK_LIMIT = 4;
    final ArrayList<String> home = new ArrayList<>(), dock = new ArrayList<>();
    final LinkedHashMap<String,Folder> folders = new LinkedHashMap<>();

    static final class Folder {
        final String id;
        final ArrayList<String> members = new ArrayList<>();
        String name;
        boolean large;
        Folder(String id, String name) { this.id = id; rename(name); }
        void rename(String value) {
            String trimmed = value.replaceAll("[\\p{Cntrl}]+"," ").trim();
            if (!trimmed.isEmpty())
                name = trimmed.substring(0, trimmed.offsetByCodePoints(0,
                        Math.min(40, trimmed.codePointCount(0, trimmed.length()))));
        }
    }

    List<String> list(boolean inDock) { return inDock ? dock : home; }

    Folder container(String app) {
        for (Folder f : folders.values()) if (f.members.contains(app)) return f;
        return null;
    }

    void remove(String key) {
        home.remove(key);
        dock.remove(key);
        Folder f = container(key);
        if (f != null) {
            f.members.remove(key);
            if (f.members.size() < 2) unpack(f);
        }
    }

    void unpack(Folder f) {
        int position = home.indexOf(f.id);
        if (position < 0) return;
        home.remove(position);
        home.addAll(position,f.members);
        folders.remove(f.id);
    }

    void extract(Folder f, String key) {
        int position = home.indexOf(f.id);
        if (position < 0 || !f.members.contains(key)) return;
        remove(key);
        home.add(position + 1,key);
    }

    void reorder(Folder f, String from, String to) {
        int i = f.members.indexOf(from), j = f.members.indexOf(to);
        if (i >= 0 && j >= 0 && i != j) Collections.swap(f.members,i,j);
    }

    void add(Folder f, String key) {
        if (folders.get(f.id) != f || folders.containsKey(key) || f.members.contains(key)) return;
        remove(key);
        f.members.add(key);
    }

    /** Dropping on an app creates a folder. Dropping on a folder appends to it.
     *  Keep drag swaps for the dock and for moving whole folders. */
    void drop(String source, String target, String defaultName) {
        if (source.equals(target)) return;
        if (folders.containsKey(source) || !home.contains(source) || !home.contains(target)) {
            swap(source,target);
            return;
        }
        Folder folder = folders.get(target);
        if (folder == null) {
            folder = new Folder("folder:" + UUID.randomUUID(),defaultName);
            folder.members.add(target);
            folders.put(folder.id,folder);
            home.set(home.indexOf(target),folder.id);
        }
        add(folder,source);
    }

    void swap(String first, String second) {
        List<String> a = list(dock.contains(first));
        List<String> b = list(dock.contains(second));
        int i = a.indexOf(first), j = b.indexOf(second);
        if (i < 0 || j < 0) return;
        if (a == b) Collections.swap(a, i, j);
        else if (!folders.containsKey(first) && !folders.containsKey(second)) {
            a.set(i, second);
            b.set(j, first);
        }
    }

    void pin(String key, boolean inDock, String replace) {
        if (folders.containsKey(key) || folders.containsKey(replace)) return;
        if (replace != null && (home.contains(key) || dock.contains(key))) {
            swap(key, replace);
            return;
        }
        List<String> target = list(inDock);
        if (replace != null && !target.contains(replace)) return;
        remove(key);
        if (replace != null) target.set(target.indexOf(replace),key);
        else target.add(key);
    }

    /** Component keys do not contain whitespace. Titles are sanitized on entry. */
    String encodeFolders() {
        StringBuilder out = new StringBuilder();
        for (Folder f : folders.values()) {
            out.append(f.id).append('\t').append(f.large ? 1 : 0).append('\t').append(f.name);
            for (String key : f.members) out.append('\t').append(key);
            out.append('\n');
        }
        return out.toString();
    }

    void restore(String savedHome, String savedDock, String savedFolders, Set<String> installed) {
        home.clear();
        dock.clear();
        folders.clear();
        HashSet<String> seen = new HashSet<>();
        LinkedHashMap<String,Folder> parsed = new LinkedHashMap<>();
        for (String line : savedFolders.split("\n")) {
            String[] fields = line.split("\t");
            if (fields.length < 4 || !fields[0].startsWith("folder:")) continue;
            Folder f = new Folder(fields[0],fields[2]);
            if (f.name == null) continue;
            f.large = fields[1].equals("1");
            for (int i=3;i<fields.length;i++) if (installed.contains(fields[i])) f.members.add(fields[i]);
            parsed.put(f.id,f);
        }
        for (String app : savedDock.split("\n"))
            if (dock.size() < DOCK_LIMIT && installed.contains(app) && seen.add(app)) dock.add(app);
        for (String key : savedHome.split("\n")) {
            Folder f = parsed.remove(key);
            if (f == null) {
                if (installed.contains(key) && seen.add(key)) home.add(key);
            } else {
                f.members.removeIf(member -> !seen.add(member));
                if (f.members.size() > 1) {
                    folders.put(f.id,f);
                    home.add(f.id);
                } else home.addAll(f.members);
            }
        }
    }

    static final class Slot {
        final String key;
        final int x, y, span;
        Slot(String key, int x, int y, int span) {
            this.key = key; this.x = x; this.y = y; this.span = span;
        }
    }

    /** Repack from stable item order for every grid width, never store pixels. */
    List<Slot> layout(int columns) {
        if (columns < 2 || columns > 30) throw new IllegalArgumentException("columns");
        int[] rows = new int[2*home.size()+1];
        ArrayList<Slot> slots = new ArrayList<>();
        for (String key : home) {
            Folder f = folders.get(key);
            int span = f != null && f.large ? 2 : 1;
            outer: for (int y=0; y<rows.length; y++) {
                for (int x=0; x<=columns-span; x++) {
                    int mask = ((1<<span)-1)<<x;
                    int last = y+span-1;
                    if (((rows[y]|rows[last]) & mask) != 0) continue;
                    rows[y] |= mask;
                    rows[last] |= mask;
                    slots.add(new Slot(key,x,y,span));
                    break outer;
                }
            }
        }
        return slots;
    }
}
