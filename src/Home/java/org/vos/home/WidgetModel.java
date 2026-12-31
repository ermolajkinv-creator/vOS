package org.vos.home;

import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.Locale;

final class WidgetModel {
    static final int WEEK=0, POWER=1, ALARM=2, COUNT=3;

    static int page(int requested) {
        return Math.floorMod(requested,COUNT);
    }

    static int step(float offset,float velocity,float density) {
        if (Math.abs(offset)<.21f && Math.abs(velocity)<620f*density) return 0;
        float direction=Math.abs(offset)>=.21f?offset:velocity;
        return direction<0 ? 1 : -1;
    }

    static int level(int value,int total) {
        if (value<0 || total<=0 || value>total) return -1;
        return Math.round(100f*value/total);
    }

    static LocalDate firstDay(LocalDate today,Locale locale) {
        int first=WeekFields.of(locale).getFirstDayOfWeek().getValue();
        return today.minusDays(Math.floorMod(today.getDayOfWeek().getValue()-first,7));
    }

    static int height(int room,int clockHeight) {
        if (room<550) return 78;
        return room-clockHeight<565 ? 87 : 103;
    }
}
