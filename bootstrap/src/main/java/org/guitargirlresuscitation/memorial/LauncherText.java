package org.guitargirlresuscitation.memorial;

import java.util.Locale;

/** Our launcher copy, independent of game assets and of the game's save slots. */
final class LauncherText {
    static final int HOME=0, SAVES=1, ABOUT=2, CHECK=3, WEBSITE=4, AUTO=5,
            CHECKING=6, CURRENT=7, AVAILABLE=8, OFFLINE=9, NO_SOURCE=10,
            MISMATCH=11, UPDATE_NOTE=12, REPOSITORIES=13, SUPPORT=14, INTRO=15, LOG=16,
            MANAGE=17, DIAGNOSTICS=18, SHORT_ABOUT=19, IMPORT_WARNING=20;
    static String get(int key) {
        return get(key, Locale.getDefault());
    }
    static String get(int key, Locale locale) {
        String lang = locale.getLanguage();
        String[] text;
        switch (lang) {
            case "zh":
                boolean traditional = locale.getScript().equalsIgnoreCase("Hant") || locale.getCountry().equals("TW") || locale.getCountry().equals("HK");
                text = traditional
                    ? new String[]{"首頁","存檔","關於與更新","檢查更新","開啟原補丁網站","啟動時檢查更新","正在檢查…","目前已是最新版本","有新版本可用","無法檢查更新，仍可離線遊玩","此安裝包未設定更新來源","更新來源的包名或簽名不符，已拒絕","請回原網站重新製作安裝包並覆蓋安裝。不要卸載或清除資料。","專案倉庫","幫助與意見回饋",
                        "開啟遊戲即可離線遊玩，無需登入。", "啟動紀錄", "存檔管理", "診斷紀錄", "關於", "匯入會覆蓋目前的存檔，建議先匯出。"}
                    : new String[]{"首页","存档","关于与更新","检查更新","打开原补丁网站","启动时检查更新","正在检查…","当前已是最新版本","有新版本可用","无法检查更新，仍可离线游玩","此安装包未设置更新来源","更新来源的包名或签名不符，已拒绝","请回原网站重新制作安装包并覆盖安装。不要卸载或清除数据。","项目仓库","帮助与反馈",
                        "打开游戏即可离线游玩，无需登录。", "启动日志", "存档管理", "诊断日志", "关于", "导入会覆盖当前存档，建议先导出。"}; break;
            case "ja": text = new String[]{"ホーム","セーブ","情報・更新","更新を確認","元のパッチサイトを開く","起動時に更新を確認","確認中…","最新版です","新しいバージョンがあります","更新を確認できません。オフラインで遊べます","更新元が設定されていません","パッケージまたは署名が一致しません","元のサイトで再パッチし、上書きインストールしてください。アンインストールやデータ削除は不要です。","リポジトリ","ヘルプ・お問い合わせ",
                        "ログイン不要でオフラインで遊べます。", "起動ログ", "セーブ管理", "診断ログ", "情報", "読み込むと現在のセーブが上書きされます。先に書き出してください。"}; break;
            case "ko": text = new String[]{"홈","저장","정보 및 업데이트","업데이트 확인","원래 패치 사이트 열기","시작 시 업데이트 확인","확인 중…","최신 버전입니다","새 버전이 있습니다","업데이트 확인 실패. 오프라인 플레이 가능","업데이트 출처가 없습니다","패키지 또는 서명이 일치하지 않습니다","원래 사이트에서 다시 패치한 뒤 덮어 설치하세요. 앱이나 데이터를 삭제하지 마세요.","저장소","도움말 및 의견 보내기",
                        "로그인 없이 오프라인으로 플레이할 수 있어요.", "시작 로그", "저장 관리", "진단 로그", "정보", "가져오면 기존 저장 데이터를 덮어씁니다. 먼저 내보내세요."}; break;
            case "vi": text = new String[]{"Trang chủ","Bản lưu","Thông tin và cập nhật","Kiểm tra cập nhật","Mở trang vá gốc","Kiểm tra khi khởi động","Đang kiểm tra…","Đã là bản mới nhất","Có phiên bản mới","Không thể kiểm tra. Vẫn chơi ngoại tuyến được","Chưa đặt nguồn cập nhật","Gói hoặc chữ ký không khớp","Vá lại tại trang gốc rồi cài đè. Không gỡ ứng dụng hoặc xóa dữ liệu.","Kho mã nguồn","Trợ giúp và phản hồi",
                        "Chơi ngoại tuyến mà không cần đăng nhập.", "Nhật ký khởi động", "Quản lý bản lưu", "Chẩn đoán", "Thông tin", "Nhập sẽ ghi đè bản lưu hiện tại. Hãy xuất trước."}; break;
            case "es": text = new String[]{"Inicio","Partidas","Información y actualizaciones","Buscar actualizaciones","Abrir sitio de parche original","Buscar al iniciar","Buscando…","Versión actualizada","Hay una nueva versión","No se pudo comprobar. Puedes jugar sin conexión","Sin origen de actualización","El paquete o la firma no coinciden","Vuelve a parchear en el sitio original e instala encima. No desinstales ni borres datos.","Repositorios","Ayuda y comentarios",
                        "Juega sin conexión y sin iniciar sesión.", "Registro de inicio", "Partidas", "Diagnóstico", "Info", "Al importar se sobrescribirán tus partidas. Expórtalas primero."}; break;
            case "it": text = new String[]{"Home","Salvataggi","Info e aggiornamenti","Controlla aggiornamenti","Apri il sito originale","Controlla all'avvio","Controllo…","Versione aggiornata","Nuova versione disponibile","Verifica non riuscita. Puoi giocare offline","Nessuna origine degli aggiornamenti","Pacchetto o firma non corrispondenti","Applica la patch sul sito originale e installa sopra. Non disinstallare o cancellare i dati.","Repository","Aiuto e segnalazioni",
                        "Gioca offline senza accedere.", "Registro di avvio", "Salvataggi", "Diagnostica", "Info", "L’importazione sovrascrive i salvataggi. Esportali prima."}; break;
            case "in": case "id": text = new String[]{"Beranda","Simpanan","Info dan pembaruan","Periksa pembaruan","Buka situs patch asal","Periksa saat mulai","Memeriksa…","Versi terbaru","Versi baru tersedia","Gagal memeriksa. Tetap dapat bermain offline","Sumber pembaruan belum diatur","Paket atau tanda tangan tidak cocok","Patch ulang di situs asal lalu pasang sebagai pembaruan. Jangan hapus aplikasi atau data.","Repositori","Bantuan dan masukan",
                        "Main offline tanpa masuk akun.", "Log mulai", "Kelola simpanan", "Diagnostik", "Tentang", "Impor akan menimpa data saat ini. Ekspor dahulu."}; break;
            case "th": text = new String[]{"หน้าหลัก","บันทึก","เกี่ยวกับและอัปเดต","ตรวจสอบอัปเดต","เปิดเว็บไซต์แพตช์เดิม","ตรวจสอบเมื่อเริ่ม","กำลังตรวจสอบ…","เป็นเวอร์ชันล่าสุดแล้ว","มีเวอร์ชันใหม่","ตรวจสอบไม่ได้ แต่ยังเล่นออฟไลน์ได้","ไม่ได้กำหนดแหล่งอัปเดต","แพ็กเกจหรือลายเซ็นไม่ตรงกัน","แพตช์ใหม่จากเว็บไซต์เดิมและติดตั้งทับ อย่าถอนการติดตั้งหรือล้างข้อมูล","คลังซอร์สโค้ด","ความช่วยเหลือและข้อเสนอแนะ",
                        "เล่นออฟไลน์ได้โดยไม่ต้องเข้าสู่ระบบ", "บันทึกการเริ่มเกม", "จัดการเซฟ", "การวินิจฉัย", "ข้อมูล", "การนำเข้าจะเขียนทับเซฟปัจจุบัน โปรดส่งออกก่อน"}; break;
            case "pt": text = new String[]{"Início","Dados salvos","Sobre e atualizações","Verificar atualizações","Abrir site original","Verificar ao iniciar","Verificando…","Versão atualizada","Nova versão disponível","Não foi possível verificar. Pode jogar offline","Sem origem de atualização","Pacote ou assinatura incompatível","Refaça o patch no site original e instale por cima. Não desinstale nem apague os dados.","Repositórios","Ajuda e feedback",
                        "Jogue offline sem fazer login.", "Registro de início", "Dados salvos", "Diagnóstico", "Sobre", "A importação substituirá os dados atuais. Exporte-os primeiro."}; break;
            case "hi": text = new String[]{"होम","सेव","जानकारी और अपडेट","अपडेट जाँचें","मूल पैच वेबसाइट खोलें","शुरू होने पर जाँचें","जाँच जारी…","नवीनतम संस्करण है","नया संस्करण उपलब्ध है","जाँच विफल। ऑफ़लाइन खेल सकते हैं","अपडेट स्रोत तय नहीं है","पैकेज या हस्ताक्षर मेल नहीं खाते","मूल वेबसाइट पर फिर पैच करके ऊपर से इंस्टॉल करें। ऐप या डेटा न मिटाएँ।","रिपॉज़िटरी","सहायता और प्रतिक्रिया",
                        "बिना लॉग इन किए ऑफ़लाइन खेलें।", "स्टार्टअप लॉग", "सेव प्रबंधन", "निदान लॉग", "परिचय", "इम्पोर्ट करने से मौजूदा सेव बदल जाएंगे। पहले एक्सपोर्ट करें।"}; break;
            default: text = new String[]{"Home","Saves","About & updates","Check for updates","Open original patch website","Check on startup","Checking…","Up to date","New version available","Cannot check; offline play is still available","This build has no update source","Update package or signer mismatch; rejected","Re-patch at the original website and install as an update. Do not uninstall or clear data.","Repositories","Help & feedback",
                        "Play offline. No sign-in needed.", "Startup log", "Save management", "Diagnostics", "About", "Importing replaces your saves. Export a copy first."};
        }
        return text[key];
    }
    private LauncherText() {}
}
