package org.guitargirlresuscitation.memorial;

import java.util.Map;
import java.nio.charset.StandardCharsets;

// Only explicitly public gameplay metadata belongs in activity strings.
final class PresenceText {
    static String[] lines(long sample, Map<Integer,String> songs, Map<Integer,String> chapters) {
        int scene = (int)(sample >>> 48), level = (int)((sample >>> 32) & 65535), item = (int)sample;
        if (scene == 10 || scene == 11) {
            String detail = scene == 10 ? "CH1 · Lily’s Room" : "CH2 · Busking";
            String state = level > 0 ? "Lily Lv." + level : "Lily";
            String title = songs.get(item);
            if (title != null && !title.isEmpty()) state += " · ♫ " + title;
            return new String[]{detail, state};
        }
        if (scene == 14) return new String[]{"CH3 · Story Map", "Choosing a stage"};
        if (scene == 13 || scene == 15) {
            String stage = item > 1000 && item % 1000 != 0 ? item / 1000 + "-" + item % 1000 : "";
            String title = chapters.get(item / 1000);
            if (!stage.isEmpty() && title != null) stage += " · " + title;
            return new String[]{scene == 13 ? "CH3 · Story" : "CH3 · Live Broadcast", stage};
        }
        return null;
    }

    static byte[] utf8(String line) {
        byte[] data = line.getBytes(StandardCharsets.UTF_8);
        if (data.length <= 128) return data;
        int n = 128;
        while ((data[n] & 0xc0) == 0x80) --n;
        return java.util.Arrays.copyOf(data, n);
    }

    static String hint(String language) {
        switch (language) {
            case "zh-Hans": return "在已登录的 Discord 上展示章节、莉莉等级、曲名或关卡和游玩时长。";
            case "zh-Hant": return "在已登入的 Discord 顯示章節、莉莉等級、曲名或關卡和遊玩時間。";
            case "ja": return "ログイン中の Discord に章、リリーのレベル、曲名やステージ、プレイ時間を表示します。";
            case "ko": return "로그인한 Discord에 챕터, 릴리 레벨, 곡 또는 스테이지와 플레이 시간을 표시합니다.";
            case "es": return "Muestra el capítulo, nivel de Lily, canción o fase y tiempo de juego en tu sesión de Discord.";
            case "pt": return "Mostra o capítulo, nível da Lily, música ou fase e tempo de jogo na sua conta do Discord.";
            case "it": return "Mostra capitolo, livello di Lily, brano o fase e tempo di gioco sul tuo profilo Discord.";
            case "vi": return "Hiện chương, cấp Lily, bài hát hoặc màn chơi và thời gian chơi trên Discord đã đăng nhập.";
            case "id": return "Tampilkan bab, level Lily, lagu atau tahap, serta durasi bermain di akun Discord yang aktif.";
            case "th": return "แสดงบท เลเวลของลิลี่ เพลงหรือด่าน และเวลาเล่นบน Discord ที่เข้าสู่ระบบไว้";
            case "hi": return "लॉग इन किए गए Discord पर अध्याय, लिली का स्तर, गाना या स्टेज और खेल का समय दिखाएँ।";
            default: return "Show your chapter, Lily’s level, song or stage and play time on the Discord account signed in on this device.";
        }
    }
}
