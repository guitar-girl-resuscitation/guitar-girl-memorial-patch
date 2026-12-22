package org.guitargirlresuscitation.memorial;

import java.util.Calendar;
import java.util.Locale;

final class LilySchedule {
    static final long DAY = 86400000L;

    static boolean quiet(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        int h = c.get(Calendar.HOUR_OF_DAY);
        return h >= 21 || h < 8;
    }

    static boolean allowed(int id) {
        return (id >= 3000 && id <= 3004) || id == 3010 || id == 3020 || id == 3030
                || id == 4000 || id == 4001 || id == 4002 || id == 5000;
    }

    // Only the two active skill reminders are time sensitive. Social messages
    // and daily greetings can wait until the device wakes for another reason.
    static boolean wakeDevice(int id) {
        return id == 4000 || id == 4002;
    }

    static String language(Locale locale) {
        String code = locale.getLanguage().toUpperCase(Locale.ROOT);
        if ("ZH".equals(code))
            return "Hant".equals(locale.getScript()) || "TW".equals(locale.getCountry())
                    || "HK".equals(locale.getCountry()) || "MO".equals(locale.getCountry()) ? "ZH_CHT" : "ZH_CHS";
        if ("IN".equals(code)) return "ID";
        return code.matches("KO|EN|JA|VI|ES|IT|ID|TH|PT|HI") ? code : "EN";
    }

    // Only used when a retired SDK blocked the client's entire daily schedule.
    static long tomorrow(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DATE, 1);
        if (!quiet(now)) {
            c.add(Calendar.MINUTE, java.util.concurrent.ThreadLocalRandom.current().nextInt(-30,30));
        }
        if (quiet(c.getTimeInMillis())) {
            c.set(Calendar.HOUR_OF_DAY, 9);
            c.set(Calendar.MINUTE, 0);
        }
        return c.getTimeInMillis();
    }
}
