package org.guitargirlresuscitation.memorial;

import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Package-private in-process transport used by the in-game NGUI memorial menu. */
final class MemorialAdminClient {
    static void recordGameplayEvent(String message) { RuntimeJournal.event(message); }
    static void showPage(String locale, long generation) {
        MemorialPanel.show(locale, generation);
    }
    static boolean execute(long generation, int action, long sequence) {
        return MemorialPanel.execute(generation, action, sequence);
    }
    static void exitToLauncher(String balances, boolean queued) {
        MemorialPanel.exitToLauncher(balances,queued);
    }
    static void dismissPage() { MemorialPanel.settingsClosed(); }
    /** One of our own texts in a game language; English when the language is unknown. */
    static String panelText(String locale, String key) throws org.json.JSONException {
        return new JSONObject(PanelStrings.get(locale)).getString(key);
    }
    static void showPlaylist(String locale, int channel, int[] ids, String[] titles, int[] playlist,
                             boolean shuffle, boolean guided) throws org.json.JSONException {
        PlaylistPanel.show(new JSONObject(PanelStrings.get(locale)), channel, ids, titles, playlist, shuffle, guided);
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
