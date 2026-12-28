package app.tapshot;

import android.content.Context;
import java.util.HashMap;
import java.util.Map;

final class Copy {
    static final Map<String,String> AR=new HashMap<>();
    static {
        String[][] entries={
            {"Test capture","اختبار الالتقاط"},{"Test screenshot","جرّب لقطة شاشة"},
            {"Compatibility mode","وضع التوافق"},
            {"Uses the alternate screen capture method. Change while capture is off.","يستخدم طريقة بديلة لالتقاط الشاشة. غيّره بعد إيقاف الالتقاط."},
            {"Keeps screen frames ready. Uses more battery. Change while capture is off.","يُبقي إطارات الشاشة جاهزة ويستهلك بطارية أكثر. غيّره بعد إيقاف الالتقاط."},
            {"Start capture to test taps.","فعّل الالتقاط لاختبار النقرات."},
            {"No screen frame received. Resume capture and try again.","لم تصل صورة الشاشة. استأنف الالتقاط وحاول مجددًا."},
            {"Enable automatic capture","تفعيل الالتقاط التلقائي"},
            {"Automatic capture starts after screen sharing is approved.","يبدأ الالتقاط تلقائيًا بعد الموافقة على مشاركة الشاشة."},
            {"Voice is off. Double tap remains available.","أُوقف الصوت. ما زال النقر مرتين متاحًا."},
            {"Resume automatic capture","استئناف الالتقاط التلقائي"},
            {"Turn off automatic capture","إيقاف الالتقاط التلقائي"},
            {"TapShot capture paused","توقف التقاط TapShot مؤقتًا"},
            {"Tap to resume automatic capture.","اضغط لاستئناف الالتقاط التلقائي."},
            {"Runs in the background while Android allows capture.","يعمل في الخلفية ما دام أندرويد يسمح بالالتقاط."},
            {"Android may request screen sharing again when a session ends.","قد يطلب أندرويد مشاركة الشاشة مجددًا عند انتهاء الجلسة."},
            {"Double tap to capture. Tap once to prepare voice.","انقر مرتين للالتقاط. انقر مرة لتجهيز الصوت."},
            {"Tap once to prepare voice.","انقر مرة لتجهيز الصوت."},
            {"Tap once and say “screen”.","انقر مرة وقل «screen»."},
            {"Voice paused to conserve memory. Use double tap if enabled.","أُوقف الصوت لتوفير الذاكرة. استخدم النقر مرتين إذا كان مفعّلًا."},
            {"Gesture capture","التقاط بالإيماءات"},
            {"Captures","الصور المحفوظة"},{"Back to controls","العودة للإعدادات"},{"Open captures","فتح الصور المحفوظة"},
            {"Stop capture session","إيقاف جلسة الالتقاط"},{"Start capture session","بدء جلسة الالتقاط"},{"Starting…","جارٍ البدء…"},
            {"Session runs until you stop it.","تستمر الجلسة حتى توقفها."},
            {"Android will ask for screen capture permission.","سيطلب Android إذن مشاركة الشاشة."},
            {"Captures","الصور المحفوظة"},{"Back to controls","العودة للإعدادات"},{"Open captures","فتح الصور المحفوظة"},
            {"Stop capture session","إيقاف جلسة الالتقاط"},{"Start capture session","بدء جلسة الالتقاط"},{"Starting…","جارٍ البدء…"},
            {"Session runs until you stop it.","تستمر الجلسة حتى توقفها."},
            {"Android will ask for screen capture permission.","سيطلب Android إذن مشاركة الشاشة."},
            {"CAPTURE ENGINE","حالة الالتقاط"},{"●  LIVE","●  نشط"},{"●  STANDBY","●  جاهز"},
            {"Session active","الجلسة نشطة"},{"Ready when you are","جاهز للالتقاط"},
            {"Tap the back of your phone to capture.","انقر على ظهر الهاتف لالتقاط الشاشة."},
            {"Capture triggers","طرق الالتقاط"},{"Choose how you want to take a screenshot.","اختر طريقة التقاط الشاشة."},
            {"Choose your triggers. Voice works only when enabled.","اختار طريقة الالتقاط. الصوت يشتغل بس لما تفعّله."},
            {"Double tap","نقرتان"},{"Tap the back twice","انقر على الظهر مرتين"},
            {"Tap + voice","نقرة وصوت"},{"Tap once, then say “screen”","انقر مرة ثم قل «screen»"},
            {"Tap sensitivity","حساسية النقر"},{"Lower","أقل"},{"Higher","أعلى"},
            {"Low","منخفضة"},{"Balanced","متوازنة"},{"High","مرتفعة"},
            {"Voice is processed on your device. Some screens may be unavailable for capture.","يُعالج الصوت على جهازك. قد يتعذر التقاط بعض الشاشات."},
            {"Saved screenshots","لقطات الشاشة المحفوظة"},{"Images are saved in Pictures / TapShot.","تُحفظ الصور في Pictures / TapShot."},
            {"No captures yet. Start a session and use a trigger to save your first screenshot.","لا توجد صور بعد. ابدأ جلسة واستخدم إحدى طرق الالتقاط."},
            {"Tap to open","اضغط للفتح"},{"Screenshot ","لقطة شاشة "},
            {"Preparing on-device voice recognition…","جارٍ تجهيز التعرف على الصوت محليًا…"},
            {"Double tap to capture.","انقر مرتين لالتقاط الشاشة."},
            {"Tap twice, or tap once and say “screen”.","انقر مرتين، أو انقر مرة وقل «screen»."},
            {"Voice unavailable. Double tap remains available if enabled.","التعرف الصوتي غير متاح. يمكنك استخدام النقر مرتين إذا كان مفعّلًا."},
            {"Microphone unavailable. Check microphone permission.","الميكروفون غير متاح. تحقق من إذن الميكروفون."},
            {"Screenshot saved.","تم حفظ لقطة الشاشة."},{"Could not save the screenshot.","تعذر حفظ لقطة الشاشة."},
            {"Could not read the screen.","تعذر قراءة الشاشة."},
            {"Keep at least one trigger enabled.","فعّل طريقة واحدة على الأقل."},
            {"Screen capture is unavailable.","التقاط الشاشة غير متاح."},
            {"Microphone permission is needed for voice. Turn off Tap + voice to use double tap only.","يلزم إذن الميكروفون للصوت. أوقف خيار النقرة والصوت لاستخدام النقر مرتين فقط."},
            {"Could not start capture session.","تعذر بدء جلسة الالتقاط."},
            {"Could not start capture. Check permissions and try again.","تعذر بدء الالتقاط. تحقق من الأذونات وحاول مجددًا."},
            {"This image is no longer available.","هذه الصورة لم تعد متاحة."},
            {"TapShot session active","جلسة TapShot نشطة"},{"Tap to open controls or stop the session.","اضغط لفتح الإعدادات أو إيقاف الجلسة."},
            {"Stop","إيقاف"},{"Capture session","جلسة الالتقاط"},{"Shows when TapShot is listening for gestures.","يعرض حالة الاستماع لإيماءات النقر."}
        };
        for(String[] e:entries)AR.put(e[0],e[1]);
    }
    static String text(Context c,String s){
        if(!"ar".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage()))return s;
        if(AR.containsKey(s))return AR.get(s);
        if(s.startsWith("Detected taps: "))return "النقرات المكتشفة: "+s.substring(15);
        if(s.startsWith("Screenshot "))return "لقطة شاشة "+s.substring(11);
        return s;
    }
}
