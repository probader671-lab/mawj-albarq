package com.mawjalbarq.app
import android.content.Intent
import android.os.Bundle
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*

import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        syncPhoneStatusBar()
        val prefs = ThemePrefs(applicationContext)
        Theme.prefs = prefs
        var accepted by mutableStateOf(TermsOfUse.accepted(this))
        if (accepted) initializeApp()
        setContent {
            MawjTheme(Accents[prefs.index]) {
                if (!accepted) {
                    TermsGate(onAccept = { initializeApp(); accepted = true }, onExit = { finish() })
                } else {
                    LaunchedEffect(Unit) { Feed.load() }
                    var entered by remember { mutableStateOf(false) }
                    androidx.compose.animation.Crossfade(
                        targetState = entered,
                        animationSpec = androidx.compose.animation.core.tween(320),
                        label = "splashToApp"
                    ) { ready ->
                        if (!ready) {
                            SplashScreen(onDone = { entered = true })
                        } else {
                            AppRoot(prefs)
                        }
                    }
                }
            }
        }
    }
    private fun initializeApp() {
        App.init(applicationContext); Media.init(applicationContext); VcdnMode.init(applicationContext); ProfileCache.init(applicationContext); HomePrefs.init(applicationContext); NavPrefs.init(applicationContext); OnboardingGuide.init(applicationContext); GuideProgress.init(applicationContext)
        Feed.init(applicationContext)
        PushWorker.ensureChannel(applicationContext); PushWorker.schedule(applicationContext)
        handleNotifIntent(intent)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (TermsOfUse.accepted(this)) handleNotifIntent(intent)
    }
    private fun handleNotifIntent(i: Intent?) {
        val vid = i?.getStringExtra("open_video_id")?.takeIf { it.isNotBlank() } ?: return
        PendingNotifNav.videoId = vid
        i.removeExtra("open_video_id")
    }
    private fun syncPhoneStatusBar() {
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (Ui.inClips) ctrl.hide(WindowInsetsCompat.Type.statusBars())
        else ctrl.show(WindowInsetsCompat.Type.statusBars())
    }
    override fun onResume() {
        super.onResume()
        syncPhoneStatusBar()
        PermissionHub.notifyPermissionUpdated()
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) syncPhoneStatusBar()
    }
    override fun onStart() { super.onStart(); Fg.on = true }
    override fun onStop() { Fg.on = false; super.onStop() }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (VolumeHud.handleKeyEvent(this, event)) return true
        return super.dispatchKeyEvent(event)
    }
}

object TermsOfUse {
    const val VERSION = 1
    private const val PREF = "terms_of_use"
    fun accepted(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("accepted_version", 0) == VERSION
    fun accept(ctx: Context): Boolean = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        .putInt("accepted_version", VERSION).putLong("accepted_at", System.currentTimeMillis()).commit()
}

@Composable
fun TermsGate(onAccept: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val text = APPROVED_TERMS_AR
    var checked by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    BackHandler(onBack = onExit)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("شروط استخدام موج البرق", style = MaterialTheme.typography.headlineSmall, fontFamily = Cairo)
                Text("النسخة ${TermsOfUse.VERSION}", style = MaterialTheme.typography.labelMedium, fontFamily = Cairo)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    text.split("\n\n").filter { it.isNotBlank() }.forEach { section ->
                        val lines = section.trim().lines()
                        Text(lines.first(), style = MaterialTheme.typography.titleMedium, fontFamily = Cairo)
                        if (lines.size > 1) Text(lines.drop(1).joinToString("\n"), style = MaterialTheme.typography.bodyLarge, fontFamily = Tajawal)
                    }
                }
                HorizontalDivider(Modifier.padding(top = 12.dp))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { checked = it; failed = false })
                    Text("قرأت الشروط وأوافق عليها", fontFamily = Cairo)
                }
                if (failed) Text("تعذر حفظ الموافقة، حاول مرة أخرى", fontFamily = Cairo, color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { if (TermsOfUse.accept(context)) onAccept() else failed = true }, enabled = checked, modifier = Modifier.weight(1f)) {
                        Text("أوافق وأتابع", fontFamily = Cairo)
                    }
                    OutlinedButton(onClick = onExit) { Text("لا أوافق", fontFamily = Cairo) }
                }
            }
        }
    }
}

private const val APPROVED_TERMS_AR = """١. الموافقة على الشروط
تنطبق هذه الشروط على استخدام تطبيق موج البرق، بما في ذلك مشاهدة المحتوى ونشره والتفاعل معه. اقرأها قبل الموافقة. إذا لم توافق عليها، فلا تستخدم التطبيق. توضح سياسة الخصوصية كيفية التعامل مع بياناتك.

٢. الحساب والأهلية
التطبيق غير موجه لمن هم دون ١٣ عاماً. إذا كنت تحتاج إلى موافقة ولي أمرك لاستخدام الخدمة وفقاً للقانون الذي ينطبق عليك، فعليك الحصول عليها أولاً. حافظ على سرية بيانات الدخول وأبلغنا إذا اشتبهت في استخدام حسابك دون إذنك. لا تنتحل شخصية أحد ولا تستخدم حساباً دون إذن صاحبه.

٣. مسؤوليتك عن المحتوى
أنت مسؤول عن الفيديوهات والصور والتعليقات وغيرها مما تنشره. لا تنشر إلا محتوى تملكه أو لديك الإذن اللازم لاستخدامه ونشره. احترم حقوق النشر والخصوصية، واحصل على الموافقات اللازمة قبل نشر صور الآخرين أو أصواتهم. لا يدل ظهور المحتوى في التطبيق على أن إدارة التطبيق توافق عليه أو تضمن صحته.

٤. المحتوى والسلوك الممنوعان
يُمنع نشر المحتوى المسروق أو غير القانوني، أو نشر الموسيقى أو العري أو المحتوى الجنسي المخالف لقواعد التطبيق. يُمنع كذلك التهديد والتحرش والتحريض على العنف ونشر البيانات الخاصة للآخرين دون إذن، والاحتيال والرسائل المزعجة. لا تحاول تجاوز أنظمة الحماية أو تعطيل عمل التطبيق أو التحايل على قرارات الإشراف.

٥. عرض محتواك وتخزينه
تبقى لك حقوقك في محتواك. عند نشره، تسمح لإدارة موج البرق باستضافته ومعالجته وعرضه وتوزيعه بالقدر اللازم لتشغيل الخدمة وفقاً لهذه الشروط وسياسة الخصوصية. لا تمنحنا هذه الموافقة ملكية محتواك. نستخدم جهات خارجية لتخزين الفيديوهات وتشغيلها، كما توضّح سياسة الخصوصية. لا نتحكم بالكامل في أماكن التخزين أو مدة بقاء النسخ لدى تلك الجهات. إذا وافقت على نشر فيديو علناً عبر موقع خارجي، فقد يبقى متاحاً هناك أو في نسخ احتفظ بها آخرون، حتى بعد إخفائه أو حذفه من التطبيق. لا تنشر محتوى لا تقبل احتمال بقائه متاحاً أو تداوله خارج التطبيق.

٦. البلاغات والمراجعة والإزالة
استخدم زر البلاغ للإبلاغ عن محتوى مخالف. يمكنك إرسال طلبات إزالة المحتوى أو بلاغات انتهاك حقوق النشر إلى mawjalbarq.app@tutamail.com مع وصف المحتوى ومكانه وسبب البلاغ. قد نستخدم فحصاً آلياً أو مراجعة بشرية. يجوز للإدارة رفض المحتوى أو إخفاؤه أو إزالته، أو تقييد الحساب أو حظره مؤقتاً أو دائماً بحسب المخالفة وبما يسمح به القانون. لطلب مراجعة القرار، راسلنا عبر البريد نفسه. لا نعد بمراجعة كل محتوى قبل ظهوره، ولا تنتقص هذه الشروط من واجباتنا القانونية في التعامل مع البلاغات.

٧. توفر الخدمة والضمانات
موج البرق تطبيق مستقل في مرحلة تجريبية (بيتا)، ولم يُطرح بعد كإصدار نهائي. لا يمثل أي جهة رسمية. يُقدّم التطبيق كما هو وحسب توفره. قد تتوقف بعض الميزات أو تتغير أو تعتمد على خدمات خارجية. بالقدر الذي يسمح به القانون، لا نقدم ضماناً بأن الخدمة ستعمل دائماً دون انقطاع أو أخطاء، أو بأن كل محتوى ينشره المستخدمون دقيق أو آمن. لا يؤثر ذلك في الضمانات والحقوق التي لا يجوز استبعادها قانوناً.

٨. حدود المسؤولية
بالقدر الذي يسمح به القانون، لا تتحمل إدارة التطبيق مسؤولية الأفعال المستقلة للمستخدمين أو محتواهم لمجرد ظهوره في التطبيق، ولا الأضرار غير المباشرة الناجمة عن استخدامه. لا تستبعد هذه الشروط أي مسؤولية أو حق لا يجوز استبعاده أو تقييده بموجب القانون، ولا تعفي الإدارة من واجباتها القانونية.

٩. المطالبات الناتجة عن مخالفتك
بالقدر الذي يسمح به القانون، قد تتحمل التكاليف والأضرار المعقولة التي تثبت نشأتها مباشرةً من مخالفتك لهذه الشروط أو تعديك على حقوق الآخرين. لا يشمل ذلك التكاليف الناتجة عن خطأ الإدارة أو ما لا يجوز تحميلك إياه قانوناً.

١٠. التغييرات والتواصل
قد نحدّث هذه الشروط. سنوضح النسخة السارية ونطلب موافقة جديدة قبل الاستخدام عند إجراء تغيير جوهري. للاستفسارات أو البلاغات أو طلب مراجعة قرار، تواصل معنا على mawjalbarq.app@tutamail.com."""
