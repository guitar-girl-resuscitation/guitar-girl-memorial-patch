package org.guitargirlresuscitation.memorial;

import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Package-private in-process transport used by the in-game NGUI memorial menu. */
final class MemorialAdminClient {
    static void recordGameplayEvent(String message) { RuntimeJournal.event(message); }
    static void showPage(String title, String[] labels, String close, String supportLocale, long generation) {
        if (supportLocale != null) labels = CurrencyText.forLocale(supportLocale).rootRows(labels);
        MemorialPanel.show(title, labels, close, supportLocale, generation);
    }
    static void showMessage(String title, String body, String close) {
        MemorialPanel.message(title, body, close);
    }
    static void showList(String title, String[] labels, boolean[] enabled,
                         String back, String close, long generation) {
        MemorialPanel.showList(title, labels, enabled, back, close, generation);
    }
    static void dismissPage() { MemorialPanel.settingsClosed(); }
    static void showCurrencyList(String locale, long generation, boolean removal) {
        CurrencyText text = CurrencyText.forLocale(locale);
        String[] labels = text.page(removal);
        boolean[] enabled = new boolean[labels.length];
        java.util.Arrays.fill(enabled, true);
        MemorialPanel.showList(removal ? text.removalTitle : text.title, labels, enabled,
                text.back, text.close, generation);
    }
    static void showCurrencyInput(String currency, String locale, long generation) {
        MemorialPanel.currencyInput(currency, CurrencyText.forLocale(locale), generation);
    }
    /** Identity comes from the active SQLite slot, never from an old PlayerPrefs key. */
    static String localMemberId(long expectedUsn) {
        if (expectedUsn <= 0) return "";
        String response = request("GET", "/memorial/v1/session", "", 0);
        if (!response.startsWith("200\n")) return "";
        try {
            JSONObject session = new JSONObject(response.substring(4));
            if (session.getLong("usn") != expectedUsn) return "";
            String memberId = session.getString("userId");
            return memberId.matches("[1-9][0-9]{0,18}") ? memberId : "";
        } catch (Exception error) {
            return "";
        }
    }
    static void lilyMessage(int id, long delayMillis, String json) {
        LilyNotifications.fromGame(id, delayMillis, json);
    }

    private static native byte[] dispatch(String method, String path, byte[] body, long sequence);

    static synchronized String request(String method, String path, String body, long requestSeq) {
        if (path == null || !path.startsWith("/memorial/v1/")) return "599\ninvalid local path";
        String operation = "admin " + method + " " + path + " seq=" + requestSeq;
        RuntimeJournal.event(operation + " begin");
        byte[] result = dispatch(method, path,
                (body == null ? "" : body).getBytes(StandardCharsets.UTF_8), requestSeq);
        String reply = result == null ? "599\nlocal dispatch failed" : new String(result, StandardCharsets.UTF_8);
        RuntimeJournal.event(operation + " status=" + reply.substring(0, 3));
        return reply;
    }

    private MemorialAdminClient() {}
}
