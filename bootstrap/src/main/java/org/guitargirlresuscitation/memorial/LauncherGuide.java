package org.guitargirlresuscitation.memorial;

import java.util.Locale;

final class LauncherGuide {
    static final int NOTIFY=0, NEW=1, RENAME=2, SELECT=3, NEXT=4, EXPORT=5,
            MOVE=6, UPDATE=7, COMMUNITY=8, INVITE=9, HIDE=10, PERMISSION=11, EMPTY=12,
            ERROR=13, NAME=14, DAILY=15;
    static String text(int key) {
        Locale locale = Locale.getDefault();
        String lang = locale.getLanguage();
        if ("in".equals(lang)) lang="id";
        if ("zh".equals(lang) && LilySchedule.language(locale).equals("ZH_CHT")) lang="tw";
        String[] copy;
        switch (lang) {
            default: copy=new String[]{
                "Messages from Lily",
                "New save",
                "Rename",
                "Use on next start",
                "Next start",
                "Export saves",
                "Export copies all saves and their names to one file. Move it to your other device and import it before starting. Import replaces every save there.",
                "Use the same patch site and your original 8.0.0 XAPK. Install the new build over this app. If Android asks you to uninstall, stop and check the source. Export your saves first.",
                "Community",
                "Join us on Discord! All languages are welcome. Our translation bot helps us chat. Ask for help there or report bugs on Discord or GitHub.",
                "Don’t show again",
                "Allow notifications in Android settings.",
                "Start a game or create a save here.",
                "Could not access saves.",
                "Choose a name",
                "Launch and update statistics"
            }; break;
            case "zh": copy=new String[]{
                "莉莉的消息",
                "新建存档",
                "修改别名",
                "下次启动使用",
                "下次启动",
                "导出存档",
                "导出会把所有存档和别名保存在一个文件里。换手机时，把文件传到新设备，启动游戏前导入即可。导入会覆盖新设备上的全部存档。",
                "先导出存档。回到上次打补丁的网站，用原版 8.0.0 XAPK 重新制作，下载后直接覆盖安装。如果系统要求卸载，请先停下，确认网站和安装包来源。",
                "玩家社区",
                "来 Discord 坐坐吧！欢迎用任何语言交流，有翻译机器人帮忙。遇到困难可以在这里求助，发现 Bug 也可以通过 Discord 或 GitHub 反馈。",
                "不再提示",
                "请在系统设置中允许通知。",
                "可以直接开始游戏，也可以在这里新建存档。",
                "无法访问存档。",
                "输入存档别名",
                "启动与更新统计"
            }; break;
            case "tw": copy=new String[]{
                "莉莉的訊息",
                "新增存檔",
                "修改別名",
                "下次啟動使用",
                "下次啟動",
                "匯出存檔",
                "匯出會將所有存檔與別名存成一個檔案。換手機時，將檔案傳到新裝置，啟動遊戲前匯入即可。匯入會覆蓋該裝置的所有存檔。",
                "先匯出存檔。回到原本的補丁網站，使用原版 8.0.0 XAPK 重新製作，下載後直接覆蓋安裝。若系統要求解除安裝，請先確認來源。",
                "玩家社群",
                "來 Discord 聊聊吧！歡迎使用任何語言，有翻譯機器人協助。需要幫忙可以在這裡提問，發現 Bug 也可以透過 Discord 或 GitHub 回報。",
                "不再顯示",
                "請在系統設定中允許通知。",
                "可以直接開始遊戲，也可以在這裡新增存檔。",
                "無法存取存檔。",
                "輸入存檔別名",
                "啟動與更新統計"
            }; break;
            case "ja": copy=new String[]{
                "リリーからのお知らせ",
                "新規セーブ",
                "名前を変更",
                "次回起動時に使う",
                "次回起動",
                "セーブの書き出し",
                "全セーブと名前を一つのファイルに保存します。機種変更時は新端末へ転送し、起動前に読み込んでください。転送先の全セーブが上書きされます。",
                "まずセーブを書き出し、前回と同じサイトで元の 8.0.0 XAPK に再度パッチを適用して上書きインストールします。削除を求められたら中止し、配布元を確認してください。",
                "コミュニティ",
                "Discord でお話ししませんか？翻訳ボットがあるのでどの言語でも歓迎です。質問は Discord へ、不具合の報告は Discord または GitHub へどうぞ。",
                "次回から表示しない",
                "端末の設定で通知を許可してください。",
                "ゲームを始めるか、ここでセーブを作成できます。",
                "セーブを開けません。",
                "セーブ名",
                "起動と更新の統計"
            }; break;
            case "ko": copy=new String[]{
                "릴리의 알림",
                "새 저장",
                "이름 변경",
                "다음 실행에 사용",
                "다음 실행",
                "저장 내보내기",
                "모든 저장 데이터와 이름을 한 파일에 담습니다. 새 기기로 옮겨 시작 전에 가져오세요. 새 기기의 모든 저장 데이터가 덮어쓰입니다.",
                "먼저 내보낸 뒤 기존 사이트에서 원본 8.0.0 XAPK를 다시 패치하고 덮어 설치하세요. 삭제하라는 메시지가 나오면 중단하고 출처를 확인하세요.",
                "커뮤니티",
                "Discord에 놀러 오세요! 번역 봇이 있어 어떤 언어든 환영해요. 질문은 Discord에서, 버그 제보는 Discord나 GitHub에서 해 주세요.",
                "다시 보지 않기",
                "기기 설정에서 알림을 허용하세요.",
                "게임을 시작하거나 여기서 새로 저장하세요.",
                "저장 데이터를 열 수 없습니다.",
                "저장 이름",
                "실행 및 업데이트 통계"
            }; break;
            case "es": copy=new String[]{
                "Mensajes de Lily",
                "Nueva partida",
                "Renombrar",
                "Usar al iniciar",
                "Próximo inicio",
                "Exportar partidas",
                "Todas las partidas y sus nombres se guardan en un archivo. Pásalo al otro dispositivo e impórtalo antes de jugar. Reemplazará todas sus partidas.",
                "Exporta primero. Usa la misma web y el XAPK original 8.0.0. Instala encima. Si Android pide desinstalar, detente y comprueba el origen.",
                "Comunidad",
                "¡Ven a Discord! Aceptamos todos los idiomas y tenemos un bot de traducción. Pide ayuda allí o informa de errores en Discord o GitHub.",
                "No volver a mostrar",
                "Permite las notificaciones en los ajustes.",
                "Inicia el juego o crea una partida aquí.",
                "No se pudo acceder a las partidas.",
                "Nombre",
                "Estadísticas de inicio y actualización"
            }; break;
            case "it": copy=new String[]{
                "Messaggi di Lily",
                "Nuova partita",
                "Rinomina",
                "Usa al prossimo avvio",
                "Prossimo avvio",
                "Esporta salvataggi",
                "Un file contiene tutti i salvataggi e i nomi. Trasferiscilo e importalo prima di giocare. Sostituirà tutti i salvataggi sul nuovo dispositivo.",
                "Esporta prima i dati. Usa lo stesso sito e lo XAPK originale 8.0.0. Installa come aggiornamento. Se Android chiede di disinstallare, fermati e controlla la fonte.",
                "Community",
                "Vieni su Discord! Tutte le lingue sono benvenute, abbiamo un bot di traduzione. Chiedi aiuto lì o segnala bug su Discord o GitHub.",
                "Non mostrare più",
                "Consenti le notifiche nelle impostazioni.",
                "Avvia il gioco o crea una partita qui.",
                "Salvataggi non accessibili.",
                "Nome",
                "Statistiche di avvio e aggiornamento"
            }; break;
            case "pt": copy=new String[]{
                "Mensagens de Lily",
                "Novo jogo",
                "Renomear",
                "Usar na próxima vez",
                "Próximo início",
                "Exportar dados",
                "Todos os jogos e nomes ficam em um arquivo. Transfira e importe antes de jogar. Isso substitui todos os dados no novo aparelho.",
                "Exporte primeiro. Use o mesmo site e o XAPK original 8.0.0. Instale como atualização. Se o Android pedir para desinstalar, pare e confira a origem.",
                "Comunidade",
                "Venha para o Discord! Aceitamos todos os idiomas e temos um bot de tradução. Peça ajuda lá ou relate bugs pelo Discord ou GitHub.",
                "Não mostrar novamente",
                "Permita notificações nos ajustes.",
                "Inicie o jogo ou crie um novo aqui.",
                "Não foi possível acessar os dados.",
                "Nome",
                "Estatísticas de uso e atualização"
            }; break;
            case "id": copy=new String[]{
                "Pesan dari Lily",
                "Simpanan baru",
                "Ganti nama",
                "Pakai saat mulai",
                "Berikutnya",
                "Ekspor simpanan",
                "Semua simpanan dan nama ada di satu file. Pindahkan ke perangkat baru dan impor sebelum bermain. Semua simpanan di sana akan diganti.",
                "Ekspor dulu. Gunakan situs yang sama dan XAPK asli 8.0.0. Pasang sebagai pembaruan. Jika diminta mencopot aplikasi, berhenti dan periksa sumbernya.",
                "Komunitas",
                "Yuk ke Discord! Semua bahasa diterima dengan bantuan bot penerjemah. Minta bantuan di sana atau laporkan bug di Discord atau GitHub.",
                "Jangan tampilkan lagi",
                "Izinkan notifikasi di pengaturan.",
                "Mulai bermain atau buat simpanan di sini.",
                "Simpanan tidak dapat dibuka.",
                "Nama",
                "Statistik pembukaan dan pembaruan"
            }; break;
            case "vi": copy=new String[]{
                "Tin nhắn từ Lily",
                "Bản lưu mới",
                "Đổi tên",
                "Dùng lần tới",
                "Lần tới",
                "Xuất bản lưu",
                "Mọi bản lưu và tên nằm trong một tệp. Chuyển sang thiết bị mới rồi nhập trước khi chơi. Dữ liệu trên thiết bị mới sẽ bị ghi đè.",
                "Xuất trước. Dùng trang cũ và XAPK gốc 8.0.0 để vá lại. Cài đè để cập nhật. Nếu phải gỡ ứng dụng, hãy dừng và kiểm tra nguồn.",
                "Cộng đồng",
                "Mời bạn vào Discord! Mọi ngôn ngữ đều được chào đón, có bot dịch hỗ trợ. Hỏi tại đó hoặc báo lỗi qua Discord hay GitHub.",
                "Không hiện lại",
                "Cho phép thông báo trong cài đặt.",
                "Bắt đầu chơi hoặc tạo bản lưu ở đây.",
                "Không thể mở bản lưu.",
                "Tên",
                "Thống kê lượt mở và cập nhật"
            }; break;
            case "th": copy=new String[]{
                "ข้อความจากลิลี่",
                "เซฟใหม่",
                "เปลี่ยนชื่อ",
                "ใช้เมื่อเปิดครั้งถัดไป",
                "ครั้งถัดไป",
                "ส่งออกเซฟ",
                "เซฟและชื่อทั้งหมดอยู่ในไฟล์เดียว ย้ายไปเครื่องใหม่แล้วนำเข้าก่อนเล่น ข้อมูลเดิมทั้งหมดในเครื่องใหม่จะถูกเขียนทับ",
                "ส่งออกก่อน ใช้เว็บเดิมและ XAPK ต้นฉบับ 8.0.0 แพตช์อีกครั้งแล้วติดตั้งทับ หากระบบขอให้ถอนการติดตั้ง ให้หยุดและตรวจสอบแหล่งที่มา",
                "ชุมชน",
                "มาคุยใน Discord กัน! ยินดีต้อนรับทุกภาษา มีบอตแปลภาษา ขอความช่วยเหลือที่นั่น หรือแจ้งบั๊กทาง Discord หรือ GitHub",
                "ไม่ต้องแสดงอีก",
                "อนุญาตการแจ้งเตือนในการตั้งค่า",
                "เริ่มเกมหรือสร้างเซฟที่นี่",
                "เปิดเซฟไม่ได้",
                "ชื่อเซฟ",
                "สถิติการเปิดเกมและอัปเดต"
            }; break;
            case "hi": copy=new String[]{
                "लिली के संदेश",
                "नया सेव",
                "नाम बदलें",
                "अगली बार इस्तेमाल करें",
                "अगली बार",
                "सेव एक्सपोर्ट करें",
                "सभी सेव और उनके नाम एक फ़ाइल में होंगे। नए डिवाइस पर भेजकर खेलने से पहले इम्पोर्ट करें। वहाँ के सभी सेव बदल जाएँगे।",
                "पहले सेव एक्सपोर्ट करें। उसी साइट पर मूल 8.0.0 XAPK को फिर पैच करके अपडेट इंस्टॉल करें। अगर ऐप हटाने को कहे तो रुकें और स्रोत जाँचें।",
                "समुदाय",
                "Discord पर आइए! सभी भाषाओं का स्वागत है। अनुवाद बॉट भी है। वहाँ मदद माँगें या Discord या GitHub पर बग बताएँ।",
                "दोबारा न दिखाएँ",
                "सेटिंग में सूचनाओं की अनुमति दें।",
                "खेल शुरू करें या नया सेव बनाएँ।",
                "सेव नहीं खुला।",
                "नाम",
                "लॉन्च और अपडेट के आँकड़े"
            }; break;
        }
        return copy[key];
    }
}
