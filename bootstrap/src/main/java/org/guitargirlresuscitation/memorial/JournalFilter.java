package org.guitargirlresuscitation.memorial;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse logcat -v brief. Never persist arbitrary Unity, platform or stderr text. */
final class JournalFilter {
    private static final Pattern LINE = Pattern.compile(
            "^([VDIWEF])/([\\w.-]+)\\s*\\(\\s*(\\d+)\\):\\s*(.*)$");
    private static final Pattern UNITY_ERROR = Pattern.compile(
            "\\b(?:[A-Za-z0-9_.]+Exception|90007|[0-9]{5,6}(?=\\b))\\b");
    private static final Pattern AUDIO_TAG = Pattern.compile(
            "FMOD|AudioTrack|AudioFlinger|libOpenSLES|OpenSLES|AAudio|AudioManager|SoundPool|MediaPlayer|AudioSystem");
    private static final Pattern AUDIO = Pattern.compile(
            "audio|fmod|opensl|mixer|speaker|soundcard|soundpool|soundbundle|sound resource|soundbgm|soundeffectdata|ana music");
    private static final Pattern STATUS = Pattern.compile(
            "\\b(?:status|error|result|code)\\s*[:=]?\\s*(-?\\d{1,5})\\b");
    private final String pid;
    private int infoLines, warningLines;

    JournalFilter(int pid) { this.pid = Integer.toString(pid); }

    static String failure(String line) {
        String text = line.toLowerCase(Locale.ROOT);
        if (text.contains("denied") || text.contains("permitted")) return "permission";
        if (text.contains("option") || text.contains("usage:")) return "arguments";
        if (text.contains("read") || text.contains("eof")) return "read";
        return "logcat";
    }

    String parse(String line) {
        Matcher m = LINE.matcher(line);
        if (!m.matches() || !pid.equals(m.group(3))) return null;
        String tag = m.group(2), msg = m.group(4);
        if (tag.equals("GGFM") || tag.equals("GGFM-SERVER")) {
            if (msg.startsWith("diag ")) return msg;
            if (tag.equals("GGFM-SERVER") && msg.matches(
                    "request dispatch: category=(?:user|store) call=(?:buyMusic|buyShop|buyPackage|userLoad)"))
                return msg;
            return null;
        }
        boolean unity = tag.equals("Unity");
        if (!unity && !AUDIO_TAG.matcher(tag).matches()) return null;
        String text = msg.toLowerCase(Locale.ROOT);
        if (!unity || AUDIO.matcher(text).find()) {
            // Bound noisy drivers without suppressing unrelated gameplay events.
            boolean problem = text.contains("fail") || text.contains("error") || text.contains("can't find");
            boolean warning = problem || "WEF".contains(m.group(1));
            if (warning ? warningLines++ >= 40 : infoLines++ >= 12) return null;
            String kind = text.contains("soundbundle") || text.contains("can't find") ? "resource" :
                    text.contains("focus") ? "focus" :
                    text.contains("underrun") ? "underrun" :
                    text.contains("init") || text.contains("create") ? "init" :
                    text.contains("mute") ? "mute" :
                    text.contains("pause") ? "pause" :
                    text.contains("resume") || text.contains("start") ? "start" :
                    text.contains("route") || text.contains("device") ? "device" : "output";
            Matcher status = STATUS.matcher(text);
            return "audio " + m.group(1) + "/" + tag + " " + kind
                    + (problem ? " error" : "")
                    + (status.find() ? " status=" + status.group(1) : "");
        }
        if (m.group(1).equals("E") || msg.contains("Error") || msg.contains("90007")) {
            Matcher error = UNITY_ERROR.matcher(msg);
            if (error.find()) return "unity error=" + error.group();
        }
        return null;
    }
}
