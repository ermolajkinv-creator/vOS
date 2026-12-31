package org.vos.home;

import java.util.Arrays;
import java.util.HashSet;

public final class HomeOrderTest {
    private static void check(HomeOrder order, String[] home, String[] dock) {
        if (!order.home.equals(Arrays.asList(home)) || !order.dock.equals(Arrays.asList(dock)))
            throw new AssertionError(order.home + " / " + order.dock);
        HashSet<String> keys = new HashSet<>(order.home);
        keys.addAll(order.dock);
        if (keys.size() != order.home.size()+order.dock.size())
            throw new AssertionError("A pin occurs more than once");
    }
    private static void must(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    private static void validate(HomeOrder order, HashSet<String> installed) {
        HashSet<String> actual = new HashSet<>();
        HashSet<String> folderIds = new HashSet<>();
        for (String key : order.dock) {
            must(installed.contains(key), "Invalid dock entry");
            must(actual.add(key), "Duplicate in dock");
        }
        for (String key : order.home) {
            HomeOrder.Folder f = order.folders.get(key);
            if (f == null) {
                must(installed.contains(key) && actual.add(key), "Invalid app " + key);
                continue;
            }
            must(folderIds.add(f.id) && f.members.size() >= 2, "Broken folder");
            for (String app : f.members)
                must(installed.contains(app) && actual.add(app), "Duplicate or missing app " + app);
        }
        must(folderIds.equals(order.folders.keySet()),"Orphan folder");
        must(actual.equals(installed),"Lost a pin");
        for (int cols : new int[]{4,5,6,4,2,3,30}) {
            HashSet<String> placed = new HashSet<>(), cells = new HashSet<>();
            for (HomeOrder.Slot slot : order.layout(cols)) {
                HomeOrder.Folder f = order.folders.get(slot.key);
                HomeOrder.FolderSize size = f == null ? HomeOrder.FolderSize.COMPACT : f.size;
                must(slot.spanX == Math.min(size.width,cols) && slot.spanY == size.height, "Incorrect span");
                must(slot.x>=0 && slot.y>=0, "Negative position");
                must(placed.add(slot.key), "Repeated tile");
                for (int x=slot.x; x<slot.x + slot.spanX; x++)
                    for (int y=slot.y; y<slot.y + slot.spanY; y++)
                        must(x<cols && cells.add(x+","+y), "Clipped or overlapping tiles");
            }
            must(placed.equals(new HashSet<>(order.home)), "Missing tile");
        }
    }

    private static HomeOrder roundTrip(HomeOrder original, HashSet<String> installed) {
        HomeOrder restored = new HomeOrder();
        restored.restore(String.join("\n",original.home),String.join("\n",original.dock),
                original.encodeFolders(), installed);
        validate(restored,installed);
        for (HomeOrder.Folder f : restored.folders.values())
            must(original.folders.get(f.id).size == f.size, "Folder size lost");
        return restored;
    }

    private static void folders() {
        HashSet<String> apps = new HashSet<>(Arrays.asList("a","b","c","d","e","f","phone"));
        HomeOrder order = new HomeOrder();
        order.restore("a\nb\nc\nd\ne\nf\na\nphone","phone","",apps);
        validate(order,apps);
        order.drop("b","a","Папка");
        HomeOrder.Folder f = order.container("a");
        must(f != null && f.members.equals(Arrays.asList("a","b")), "Could not create folder");
        f.rename("  Избранное\t✨\n  ");
        f.size = HomeOrder.FolderSize.LARGE;
        order.drop("c",f.id,"Папка");
        order.add(f,"b");
        order.add(f,f.id);
        order.drop("phone",f.id,"Папка");
        must(order.dock.equals(Arrays.asList("phone")),"Dock must not consume folders");
        order.drop("e","d","Вторая");
        order.container("d").size = HomeOrder.FolderSize.WIDE;
        order.swap(f.id,"f");
        order = roundTrip(order,apps);
        f = order.container("a");
        must(f.size == HomeOrder.FolderSize.LARGE && f.name.equals("Избранное ✨"),"Folder title or size missing");
        must(f.members.equals(Arrays.asList("a","b","c")), "Member order changed");
        order.reorder(f,"c","a");
        must(f.members.equals(Arrays.asList("c","b","a")), "Reorder inside folder");
        order.extract(f,"c");
        must(order.home.contains("c"),"Moved app missing");
        order.extract(f,"b");
        must(!order.folders.containsKey(f.id) && order.home.contains("a"),"Missing auto-collapse");
        order.unpack(order.container("d"));
        validate(order,apps);
        must(order.folders.isEmpty(), "Ungroup left a folder");
        order.drop("a","f","Папка");
        apps.remove("f");
        order = roundTrip(order,apps);
        must(order.folders.isEmpty() && order.home.contains("a"),"Stale app after uninstall");
        order.drop("e","c","Папка");
        order.pin("c",true,null);
        validate(order,apps);
        must(order.dock.contains("c") && order.folders.isEmpty(),"Move from folder to dock");
        HomeOrder many = new HomeOrder();
        apps.clear();
        for (int i=0; i<120; i++) {
            String id = "app"+i;
            apps.add(id);
            many.pin(id,false,null);
            if (i%3 == 2) {
                many.drop(id,"app"+(i-1),"Игры");
                HomeOrder.FolderSize[] sizes = HomeOrder.FolderSize.values();
                many.container(id).size = sizes[(i/3)%sizes.length];
            }
        }
        roundTrip(many,apps);
        System.out.println("Folders, drag targets, persistence, uninstall, resize and reflow passed");
    }
    private static void sizes() {
        HashSet<String> installed = new HashSet<>(Arrays.asList("a","b","c","d","e","f","g"));
        HomeOrder order = new HomeOrder();
        order.restore("folder:a\nfolder:b\nfolder:c\ng","","folder:a\t0\tOne\ta\tb\n" +
                "folder:b\t1\tTwo\tc\td\nfolder:c\t8×9\tThree\te\tf\n", installed);
        validate(order,installed);
        must(order.container("a").size == HomeOrder.FolderSize.COMPACT, "Old compact flag");
        must(order.container("c").size == HomeOrder.FolderSize.LARGE, "Old large flag");
        must(order.container("e").size == HomeOrder.FolderSize.COMPACT, "Invalid footprint");
        int[][] spans = {{1,1},{1,2},{2,1},{2,2},{4,2}};
        HomeOrder.FolderSize[] sizes = HomeOrder.FolderSize.values();
        must(sizes.length == spans.length, "Missing folder shapes");
        for (int i=0; i<sizes.length; i++) {
            HomeOrder.FolderSize size = sizes[i];
            int x = spans[i][0], y = spans[i][1];
            must(size.label().equals(x+"×"+y), "Wrong picker label");
            must(size.shortcuts(15) == x*y-1, "Missing open cell");
            must(size.shortcuts(2) == Math.min(2,x*y-1), "Shortcut without app");
            order.container("a").size = size;
            for (HomeOrder.FolderSize next : sizes) {
                order.container("c").size = next;
                order = roundTrip(order, installed);
                HomeOrder.Slot first = order.layout(4).get(0);
                must(first.x==0 && first.y==0 && first.spanX==x && first.spanY==y,
                        "Footprint mismatch " + size);
            }
        }
        // A wide folder must start below a partial row on a 4-column screen.
        order.container("a").size = HomeOrder.FolderSize.TALL;
        order.container("c").size = HomeOrder.FolderSize.PANORAMA;
        HomeOrder.Slot wide = order.layout(4).get(1);
        must(wide.x==0 && wide.y==2, "Overlaps preceding vertical folder");
        wide = order.layout(5).get(1);
        must(wide.x==1 && wide.y==0, "Did not reclaim available columns");
        System.out.println("Five folder sizes, shortcuts, legacy flags and mixed layouts passed");
    }

    public static void main(String[] args) {
        HomeOrder order = new HomeOrder();
        order.pin("studio",false,null);
        order.pin("clock",false,null);
        order.pin("phone",true,null);
        order.pin("browser",true,null);
        check(order,new String[]{"studio","clock"},new String[]{"phone","browser"});
        order.swap("clock","studio");
        order.swap("phone","browser");
        check(order,new String[]{"clock","studio"},new String[]{"browser","phone"});
        order.swap("studio","phone");
        check(order,new String[]{"clock","phone"},new String[]{"browser","studio"});
        order.pin("camera",true,"browser");
        check(order,new String[]{"clock","phone"},new String[]{"camera","studio"});
        order.pin("studio",false,"clock");
        check(order,new String[]{"studio","phone"},new String[]{"camera","clock"});
        order.pin("clock",false,null);
        order.pin("clock",false,null);
        order.swap("uninstalled","phone");
        order.remove("studio");
        check(order,new String[]{"phone","clock"},new String[]{"camera"});
        folders();
        sizes();
        System.out.println("Pinning, removing, moving, replacing and swapping passed");
    }
}
