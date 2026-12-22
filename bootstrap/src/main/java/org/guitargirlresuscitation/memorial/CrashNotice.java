package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;
import java.util.Locale;

/** Only a platform crash reason or our own uncaught Java failure qualifies. */
final class CrashNotice {
    private CrashNotice() {}
    static String[] words(){
        Locale locale=Locale.getDefault();
        String key=locale.getLanguage();
        if ("zh".equals(key)) key="Hant".equals(locale.getScript()) ||
                java.util.Arrays.asList("TW","HK","MO").contains(locale.getCountry())?"zh-Hant":"zh-Hans";
        if ("in".equals(key)) key="id";
        switch(key){
            default: return new String[]{"The game crashed last time", "You can export a ZIP of the diagnostic log. Review it before sharing it privately with the developers on Discord. Nothing is uploaded automatically.", "Export ZIP", "Log saved. Open Discord for help?"};
            case "zh-Hans": return new String[]{"上次运行时游戏崩溃了", "可以把诊断日志打包成 ZIP，到 Discord 找开发者帮忙。发送前请检查日志内容，建议私下分享。不会自动上传。", "打包日志", "日志已保存，去 Discord 寻求帮助吗？"};
            case "zh-Hant": return new String[]{"上次執行時遊戲當掉了", "可以把診斷記錄打包成 ZIP，到 Discord 找開發者協助。傳送前請檢查內容，建議私下分享。不會自動上傳。", "打包記錄", "記錄已儲存，要前往 Discord 求助嗎？"};
            case "ja": return new String[]{"前回ゲームが異常終了しました", "診断ログを ZIP で保存できます。内容を確認し、Discord で開発者に個別にご相談ください。自動送信はしません。", "ZIP を保存", "保存しました。Discord を開きますか？"};
            case "ko": return new String[]{"지난번에 게임이 비정상 종료됐어요", "진단 로그를 ZIP으로 저장할 수 있어요. 내용을 확인한 후 Discord에서 개발자에게 개인적으로 문의해 주세요. 자동 전송되지 않아요.", "로그 저장", "저장했어요. Discord를 열까요?"};
            case "es": return new String[]{"El juego se cerró inesperadamente", "Guarda el registro en ZIP. Revísalo antes de compartirlo en privado con los desarrolladores en Discord. No se sube automáticamente.", "Guardar ZIP", "Registro guardado. ¿Abrir Discord?"};
            case "it": return new String[]{"Il gioco si è chiuso in modo anomalo", "Salva il log in ZIP e controllalo prima di condividerlo in privato con gli sviluppatori su Discord. Nessun invio automatico.", "Salva ZIP", "Log salvato. Aprire Discord?"};
            case "pt": return new String[]{"O jogo fechou inesperadamente", "Salve o registro em ZIP. Confira antes de compartilhar em privado com os desenvolvedores no Discord. Não há envio automático.", "Salvar ZIP", "Registro salvo. Abrir o Discord?"};
            case "vi": return new String[]{"Trò chơi đã gặp sự cố", "Bạn có thể lưu nhật ký dạng ZIP. Hãy kiểm tra trước khi gửi riêng cho nhà phát triển trên Discord. Không tự động tải lên.", "Lưu ZIP", "Đã lưu. Mở Discord để được hỗ trợ?"};
            case "th": return new String[]{"เกมปิดตัวลงผิดปกติในครั้งก่อน", "บันทึกข้อมูลวินิจฉัยเป็น ZIP ตรวจสอบก่อนส่งให้ผู้พัฒนาทางข้อความส่วนตัวใน Discord ไม่มีการอัปโหลดอัตโนมัติ", "บันทึก ZIP", "บันทึกแล้ว เปิด Discord เพื่อขอความช่วยเหลือไหม"};
            case "id": return new String[]{"Gim terhenti secara tak terduga", "Simpan log sebagai ZIP. Periksa isinya sebelum mengirim secara pribadi kepada pengembang di Discord. Tidak ada unggahan otomatis.", "Simpan ZIP", "Log tersimpan. Buka Discord?"};
            case "hi": return new String[]{"पिछली बार गेम क्रैश हो गया था", "लॉग को ZIP में सेव कर सकते हैं। जाँचकर Discord पर डेवलपर को निजी तौर पर भेजें। अपने आप अपलोड नहीं होगा।", "ZIP सेव करें", "लॉग सेव हुआ। मदद के लिए Discord खोलें?"};
        }
    }

    // Track the previous *main* process, not the short-lived handoff process.
    private static boolean checked;
    static synchronized String take(Activity activity,String javaFailure){
        if(checked)return "";
        checked=true;
        SharedPreferences prefs=activity.getSharedPreferences("ggfm_diagnostics",Context.MODE_PRIVATE);
        int pid=prefs.getInt("last_main_pid",-1);
        long since=prefs.getLong("last_main_start",0);
        long now=System.currentTimeMillis();
        String evidence="";
        if(Build.VERSION.SDK_INT>=30 && pid>0){
            try { evidence=Api30.read(activity,pid,since); }
            catch(RuntimeException failure){android.util.Log.w("GGFM","exit history unavailable",failure);}
        }
        prefs.edit().putInt("last_main_pid",Process.myPid()).putLong("last_main_start",now)
                .remove("fatal_java").remove("last_session").apply();
        if(!javaFailure.isEmpty())evidence+="\n"+javaFailure;
        return evidence;
    }

    private static final class Api30 {
        static String read(Activity activity,int pid,long since){
            ActivityManager am=activity.getSystemService(ActivityManager.class);
            for(ApplicationExitInfo exit:am.getHistoricalProcessExitReasons(activity.getPackageName(),pid,4)){
                if(!activity.getApplicationInfo().processName.equals(exit.getProcessName())
                        || exit.getPid()!=pid || exit.getTimestamp()<since)continue;
                int reason=exit.getReason();
                if(reason!=ApplicationExitInfo.REASON_CRASH && reason!=ApplicationExitInfo.REASON_CRASH_NATIVE)
                    return "";
                return "[ERROR] "+(reason==ApplicationExitInfo.REASON_CRASH_NATIVE?"native":"Java")
                        +" crash timestamp="+exit.getTimestamp()+" status="+exit.getStatus();
            }
            return "";
        }
    }
}
