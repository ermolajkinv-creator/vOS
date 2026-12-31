package org.vos.home;

import java.time.LocalDate;
import java.util.Locale;

public final class WidgetModelTest {
    private static void must(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) {
        must(WidgetModel.page(-1)==WidgetModel.ALARM);
        must(WidgetModel.page(3)==WidgetModel.WEEK);
        must(WidgetModel.step(-.29f,0,2)==1);
        must(WidgetModel.step(.6f,0,2)==-1);
        must(WidgetModel.step(.075f,300,2)==0);
        must(WidgetModel.step(-.12f,-1600,2)==1);
        must(WidgetModel.step(.12f,1600,3)==0);
        must(WidgetModel.level(-1,100)==-1);
        must(WidgetModel.level(4,0)==-1);
        must(WidgetModel.level(101,100)==-1);
        must(WidgetModel.level(0,100)==0);
        must(WidgetModel.level(87,87)==100);
        must(WidgetModel.level(2,3)==67);
        Locale ru=Locale.forLanguageTag("ru-RU");
        LocalDate first=LocalDate.of(2027,1,1);
        must(WidgetModel.firstDay(first,ru).equals(LocalDate.of(2026,12,28)));
        must(WidgetModel.firstDay(first,Locale.US).equals(LocalDate.of(2026,12,27)));
        LocalDate leap=LocalDate.of(2024,2,29);
        must(WidgetModel.firstDay(leap,ru).plusDays(3).equals(leap));
        must(WidgetModel.height(360,150)<WidgetModel.height(660,200));
        must(WidgetModel.height(800,280)<WidgetModel.height(800,100));
        System.out.println("Widget stack page wrapping, gestures, battery, calendar and sizes passed");
    }
}
