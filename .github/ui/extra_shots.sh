# 16 दिसंबर 2026 (मालिक: Liquid Orange skin - "A to Z सब स्क्रीन का स्क्रीनशॉट, वेबसाइट बिल्डर छोड़ के").
# shots.sh के run() के अंदर source होता है ($tag, $PKG, $OUT, go, shot, tap, revive मौजूद).
# हर स्क्रीन खोलो -> तस्वीर -> बंद. कोई स्क्रीन न खुले (permission / exported नहीं) तो भी आगे बढ़ो.
xs() { local n=$1; shift; go "$@" >/dev/null 2>&1 || true; shot ${tag}_z_${n} 4; adb shell input keyevent KEYCODE_BACK; adb shell am force-stop $PKG; }
xs 01_assist        .DKAssistActivity
xs 02_template      .template.TemplateSettingsActivity
xs 03_auto          .auto.AutoSettingsActivity
xs 04_provider      .CustomProviderActivity
xs 05_teacher       .TeacherActivity
xs 06_screenshare   .ScreenShareActivity
xs 07_onboarding    .onboard.OnboardingActivity
xs 08_calibration   .onboard.CalibrationActivity
xs 09_story         .StoryWriterActivity
xs 10_content       .ContentWriterActivity
xs 11_longtext      .LongTextActivity
xs 12_studio        .StudioActivity
xs 13_notebook      .NotebookActivity
xs 14_secure        .SecureSetupActivity
xs 15_ironlock      .ironlock.IronLockActivity
xs 16_ironadb       .ironlock.IronAdbActivity
xs 17_twperm        .typewriter.TwPermActivity
xs 18_backup        .backup.BackupActivity
xs 19_connectors    .connect.ConnectorsActivity
xs 20_wakelock      .wake.WakeLockActivity
xs 21_unlockwake    .UnlockWakeActivity
xs 22_findphone     .FindPhoneActivity
xs 23_facewho       .FaceWhoActivity
xs 24_watchman      .WatchmanActivity
xs 25_translator    .translate.TranslatorActivity
xs 26_bosscheck     .BossCheckActivity
xs 27_applock       .AppLockActivity
xs 28_deletemedia   .DeleteMediaActivity
xs 29_callring      .CallRingPickActivity
xs 29b_guardalarm   .GuardAlarmActivity
xs 29c_browser      .BrowserShowActivity
xs 29d_confirm      .plus.ConfirmActivity
xs 29e_share        .agent.android.ShareToDKActivity
for s in ui voice profile debug theme; do xs 30_settings_$s .SettingsActivity --es section $s; done
# Theme सूची खुली (Liquid Orange सबसे ऊपर)
go .SettingsActivity --es section ui; sleep 4; tap "Themes" && shot ${tag}_z_31_themes_open 2
adb shell input swipe 540 1600 540 700 400; shot ${tag}_z_31b_themes_scroll 2
adb shell am force-stop $PKG
timeout 20 adb logcat -d -s PlainLookErr > "$OUT/${tag}_plainlook_err.txt" || true
timeout 20 adb logcat -d | grep -E "ANR in|Skipped [0-9]+ frames|Davey|FATAL|dk.assistant.*Exception" | tail -80 > "$OUT/${tag}_jank.txt" || true
