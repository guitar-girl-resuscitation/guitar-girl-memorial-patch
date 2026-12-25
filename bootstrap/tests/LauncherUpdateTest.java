package org.guitargirlresuscitation.memorial;
import java.util.Locale;
public final class LauncherUpdateTest {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) {
        java.util.Map<Integer,String> songs = java.util.Collections.singletonMap(4,"Alone Time");
        java.util.Map<Integer,String> chapters = java.util.Collections.singletonMap(2,"Moa's Story");
        check(PresenceText.lines(7L << 48, songs, chapters) == null);
        String[] room = PresenceText.lines((10L << 48) | (5825L << 32) | 4, songs, chapters);
        check(room[0].startsWith("CH1") && room[1].equals("Lily Lv.5825 · ♫ Alone Time"));
        String[] street = PresenceText.lines((11L << 48) | (2316L << 32), songs, chapters);
        check(street[0].startsWith("CH2") && street[1].equals("Lily Lv.2316"));
        check(PresenceText.lines((15L << 48) | 2018, songs, chapters)[1].equals("2-18 · Moa's Story"));
        check(PresenceText.lines((14L << 48) | 2018, songs, chapters)[1].equals("Choosing a stage"));
        check(PresenceText.utf8(String.join("", java.util.Collections.nCopies(100,"莉"))).length == 126);
        java.net.ProxySelector original = java.net.ProxySelector.getDefault();
        try {
            LegacyNetworkPolicy.install("https://patch.example");
            java.net.ProxySelector policy = java.net.ProxySelector.getDefault();
            check(policy.select(java.net.URI.create("https://patch.example:443/api/v1/update")) != null);
            for (String blocked : new String[]{"http://patch.example/", "https://old.example/",
                    "https://patch.example:8443/", "https://patch.example.other.example/"}) {
                try {
                    policy.select(java.net.URI.create(blocked));
                    throw new AssertionError("Legacy network URL allowed");
                } catch (SecurityException expected) { }
            }
        } finally {
            java.net.ProxySelector.setDefault(original);
        }
        String game=new String(new char[64]).replace('\0','a');
        check(!UpdateRules.gameChanged(800001,800009,game,game));
        check(UpdateRules.gameChanged(800001,800009,game,game.replace('a','b')));
        check(UpdateRules.gameChanged(800001,800009,"",""));
        check(!UpdateRules.gameChanged(800009,800001,game,""));
        check(!UpdateRules.upgraded(0,800061,false));
        check(UpdateRules.upgraded(0,800061,true));
        check(UpdateRules.upgraded(800060,800061,true));
        check(!UpdateRules.upgraded(800061,800061,true));
        check(!UpdateRules.upgraded(800061,800060,true));
        check(!UpdateRules.shouldReport(false,30,29));
        check(!UpdateRules.shouldReport(true,30,30));
        check(UpdateRules.shouldReport(true,31,30));
        check(UpdateRules.newer(800001, 800009));
        check(!UpdateRules.newer(800009, 800009));
        check(!UpdateRules.newer(800009, 800001));
        check(!UpdateRules.newer(800009, Long.MAX_VALUE));
        check(UpdateRules.compatible("same", "AABB", "same", "aa:bb"));
        check(!UpdateRules.compatible("same", "AABB", "different", "AABB"));
        check(!UpdateRules.compatible("same", "AABB", "same", "CCDD"));
        check(UpdateRules.compatibleAbi(new String[]{"armeabi-v7a"}, "armeabi-v7a"));
        check(!UpdateRules.compatibleAbi(new String[]{"armeabi-v7a"}, "arm64-v8a"));
        check(UpdateRules.compatibleAbi(new String[]{"arm64-v8a", "armeabi-v7a"}, "armeabi-v7a"));
        check(!UpdateRules.compatibleAbi(new String[]{"arm64-v8a"}, "armeabi-v7a"));
        check(!UpdateRules.compatibleAbi(new String[]{"x86"}, "x86"));
        check(UpdateRules.compatibleAbis(new String[]{"armeabi-v7a"}, new String[]{"arm64-v8a", "armeabi-v7a"}));
        check(UpdateRules.compatibleAbis(new String[]{"arm64-v8a"}, new String[]{"arm64-v8a", "armeabi-v7a"}));
        check(!UpdateRules.compatibleAbis(new String[]{"x86"}, new String[]{"arm64-v8a", "armeabi-v7a"}));
        for (String locale : new String[]{"en","zh-CN","zh-TW","ja","ko","vi","es","it","id","th","pt","hi","fr"}) {
            Locale.setDefault(Locale.forLanguageTag(locale));
            for (int key = 0; key <= LauncherText.IMPORT_WARNING; key++) check(!LauncherText.get(key).trim().isEmpty());
            for (int key=0; key<=LauncherGuide.DAILY; key++) check(!LauncherGuide.text(key).trim().isEmpty());
            for (int key = 0; key < 7; key++) check(!DiagnosticText.get(key).trim().isEmpty());
        }
        check(LilySchedule.language(Locale.forLanguageTag("zh-Hant")).equals("ZH_CHT"));
        check(LilySchedule.language(Locale.forLanguageTag("zh-CN")).equals("ZH_CHS"));
        check(LilySchedule.language(Locale.forLanguageTag("fr")).equals("EN"));
        check(LilySchedule.allowed(3030) && LilySchedule.allowed(5000) && !LilySchedule.allowed(3005));
        for (int id : new int[]{3000,3001,3002,3003,3004,3010,3020,3030,4001,5000})
            check(LilySchedule.allowed(id) && !LilySchedule.wakeDevice(id));
        check(LilySchedule.wakeDevice(4000) && LilySchedule.wakeDevice(4002));
        for (String zone : new String[]{"America/Chicago","Asia/Tokyo","Australia/Brisbane"}) {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone));
            java.util.Calendar c = java.util.Calendar.getInstance();
            for (int hour=0;hour<24;hour++) {
                c.set(2026,java.util.Calendar.MARCH,7,hour,0,0);
                check(LilySchedule.quiet(c.getTimeInMillis()) == (hour<8 || hour>=21));
                long next = LilySchedule.tomorrow(c.getTimeInMillis());
                check(next>c.getTimeInMillis() && !LilySchedule.quiet(next));
                java.util.Calendar target=java.util.Calendar.getInstance();
                target.setTimeInMillis(next);
                check(target.get(java.util.Calendar.DAY_OF_MONTH)==8);
            }
        }
        System.out.println("Launcher localization and update identity rules passed");
    }
}
