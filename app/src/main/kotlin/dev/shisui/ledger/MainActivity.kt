package dev.shisui.ledger

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color as NativeColor
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import javax.crypto.AEADBadTagException

class MainActivity : FragmentActivity() {
    val app get()=application as LedgerApp
    var tick by mutableIntStateOf(0)
    var resumedAt by mutableIntStateOf(0)
        private set
    private var locked by mutableStateOf(false)
    private var requesting=false
    var picker by mutableStateOf<PickerRequest?>(null)
    var digestDay by mutableStateOf<LocalDate?>(null)
    private fun handleNotification(intent:Intent) {
        if(intent.action!=Evening.OPEN_REPORT) return
        val day=runCatching { LocalDate.ofEpochDay(intent.getLongExtra("day",-1L)) }.getOrNull() ?: return
        if(day in LocalDate.of(1971,1,1)..LocalDate.now()) digestDay=day
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        handleNotification(intent)
    }
    var chosenSource by mutableStateOf<Pair<String,String>?>(null)
    // Let Android enumerate activities. No installed-app inventory or broad package visibility.
    private val chooseSource=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result->
        if(result.resultCode==RESULT_OK) {
            val pkg=result.data?.component?.packageName
            when {
                pkg==null -> toast("系统未返回应用信息，请手动填写包名")
                pkg in builtInSources || pkg in smsPackages -> chosenSource=sourceId(pkg,null) to ""
                pkg in app.settings.extra -> toast("已添加这个来源")
                pkg.startsWith("dev.shisui.ledger") -> toast("请选择其他支付应用")
                else -> {
                    val name=runCatching {
                        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg,0)).toString().take(12)
                    }.getOrDefault("")
                    chosenSource=pkg to name
                }
            }
        }
    }
    fun choosePaymentApp() {
        val activities=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val request=Intent(Intent.ACTION_PICK_ACTIVITY)
            .putExtra(Intent.EXTRA_INTENT,activities).putExtra(Intent.EXTRA_TITLE,"选择支付应用")
        runCatching { chooseSource.launch(request) }.onFailure { toast("系统未提供应用选择器，请手动填写包名") }
    }
    private var fileRequest: ((Uri?)->Unit)?=null
    private var fileResult: Uri?=null
    private val files=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result->
        fileResult=if(result.resultCode==RESULT_OK) result.data?.data else null
        if(fileResult==null || !locked) deliverFile()
    }
    private fun deliverFile() {
        val pending=fileRequest; val uri=fileResult
        fileResult=null; fileRequest=null
        if(pending!=null) pending(uri)
        else if(uri!=null) toast("操作已中断，请重新选择文件")
    }
    // Registration outlives each screen. No URI is processed until the user has unlocked the app.
    fun pickFile(intent: Intent, result: (Uri?)->Unit) {
        if(locked || fileRequest!=null) { result(null); return }
        fileRequest=result
        runCatching { files.launch(intent) }.onFailure {
            deliverFile()
            toast("无法打开手机的文件选择器")
        }
    }
    private val prefListener=SharedPreferences.OnSharedPreferenceChangeListener { _,_ -> tick++ }

    override fun attachBaseContext(base: Context) {
        val config=Configuration(base.resources.configuration)
        config.setLocale(Locale.SIMPLIFIED_CHINESE)
        super.attachBaseContext(base.createConfigurationContext(config))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.repository.start()
        app.settings.store.registerOnSharedPreferenceChangeListener(prefListener)
        locked=app.settings.lock
        secure(locked)
        if(savedInstanceState==null)handleNotification(intent)
        enableEdgeToEdge()
        setContent {
            val n=rememberNavigator(this)
            val version=tick
            val setting=remember(version) { app.settings.theme }
            val choice=if(n.page==Page.THEMES)n.previewTheme else setting
            val appearance=Folio.resolve(choice,isSystemInDarkTheme())
            val colors=remember(appearance) { Ink(appearance) }
            val dark=colors.dark
            val scheme=remember(colors){colors.scheme()}
            LaunchedEffect(dark) {
                val style=if(dark) SystemBarStyle.dark(NativeColor.TRANSPARENT)
                    else SystemBarStyle.light(NativeColor.TRANSPARENT,NativeColor.BLACK)
                enableEdgeToEdge(statusBarStyle=style,navigationBarStyle=style)
            }
            MaterialTheme(colorScheme=scheme) {
                CompositionLocalProvider(LocalInk provides colors,LocalNav provides n, LocalTick provides version) {
                    BoxWithConstraints(Modifier.fillMaxSize().ambient().windowInsetsPadding(WindowInsets.safeDrawing),
                        contentAlignment=Alignment.TopCenter) {
                        val bound=if(maxWidth>maxHeight && maxHeight<590.dp)808.dp else 690.dp
                        Box(Modifier.widthIn(max=bound).fillMaxSize()) {
                            if (locked) {
                                BackHandler { moveTaskToBack(true) }
                                Surface(Modifier.fillMaxSize(),color=ink.background) {
                                    Column(Modifier.fillMaxSize().padding(36.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                                        Mark(72); Gap(20); Txt("知流记账",25,weight=FontWeight.Bold); Gap(32)
                                        Primary("解锁账本",icon=R.drawable.g_fingerprint_pattern) { authenticate(false) }
                                    }
                                }
                            } else LedgerRoot(n)
                        }
                    }
                }
            }
        }
    }
    fun secure(value: Boolean) {
        if(value) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    fun authenticate(configure: Boolean) {
        if (requesting) return
        if (!getSystemService(KeyguardManager::class.java).isDeviceSecure) {
            if (configure) toast("请先在系统设置中添加锁屏密码或指纹")
            else toast("请先恢复手机锁屏密码，再回来解锁")
            return
        }
        val prompt=BiometricPrompt(this,ContextCompat.getMainExecutor(this),object: BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationError(code: Int,msg: CharSequence) { requesting=false }
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                requesting=false
                if (configure) {
                    app.settings.lock=!app.settings.lock
                    secure(app.settings.lock)
                    getSystemService(android.app.NotificationManager::class.java).cancelAll()
                }
                locked=false
                if (fileResult!=null) deliverFile()
            }
        })
        requesting=true
        try {
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(if(configure)"修改账本锁" else "解锁知流记账")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build())
        } catch (_: Exception) { requesting=false; toast("无法打开系统验证") }
    }
    override fun onResume() {
        super.onResume()
        resumedAt++
        tick++
        app.listener.foreground()
        val application=app
        application.repository.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { Evening.schedule(application) }
        }
        if (locked && !requesting) authenticate(false)
    }
    override fun onPause() {
        app.listener.background()
        super.onPause()
    }
    override fun onStop() {
        if(!isChangingConfigurations)releaseGalleryCache()
        if (app.settings.lock && !isChangingConfigurations) {
            locked=true
            picker=null
        }
        super.onStop()
    }
    override fun onDestroy() {
        picker=null
        fileResult=null
        if(fileRequest!=null) deliverFile()
        app.settings.store.unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onDestroy()
    }
    fun toast(text: String) { Toast.makeText(this,text,Toast.LENGTH_SHORT).show() }
}

val LocalTick=compositionLocalOf { 0 }
enum class Page { THEMES, HOME, STATS, ACCOUNTS, ACCOUNT, CALENDAR, BILLS, SETTINGS, AUTO, BANK_CHECK, SOURCES, EVENING, TRANSFER, SEARCH, PENDING, TRASH, DETAIL, EDIT, BUDGET, RULES, GUIDE, SIMULATE, CATEGORY }
val tabs = listOf(Page.HOME,Page.STATS,Page.CALENDAR,Page.SETTINGS)
@Composable fun rememberNavigator(activity: MainActivity): Navigator {
    val scope=rememberCoroutineScope()
    return remember(activity) { Navigator(activity,scope) }
}

class Navigator(val host: MainActivity,private val scope: CoroutineScope) {
    val app get()=host.app
    val options get()=app.settings
    val repo get()=app.repository
    var tab by mutableStateOf(Page.HOME)
    val stack=mutableStateListOf<Page>()
    val page get()=stack.lastOrNull() ?: tab
    var focus by mutableStateOf("")
    var edit by mutableStateOf<Entry?>(null)
    var draft: EntryDraft?=null
    var transfer=TransferState()
    var createDate by mutableStateOf(LocalDate.now())
    var month by mutableStateOf(YearMonth.now())
    var selectedDay by mutableStateOf(LocalDate.now())
    var today by mutableStateOf(LocalDate.now())
    var masked by mutableStateOf(options.amountsHidden)
        private set
    fun toggleMask() {
        masked=!masked
        options.amountsHidden=masked
        if(masked) Evening.dismiss(app)
    }
    var dayMode by mutableStateOf(false)
    var accountFilter by mutableStateOf("")
    var accountName by mutableStateOf("")
    var billFilter by mutableIntStateOf(0)
    var billQuery by mutableStateOf("")
    var searchFilter by mutableIntStateOf(0)
    var startTyping=false
    fun bills(filter:Int=0) { billQuery="";billFilter=filter; push(Page.BILLS) }
    fun setDate(day:LocalDate) { selectedDay=day; month=YearMonth.from(day) }
    fun setPeriod(target:YearMonth) {
        month=target;selectedDay=if(target==YearMonth.from(today))today else target.atDay(1)
    }
    fun openAccount(name:String) { accountName=name; push(Page.ACCOUNT) }
    fun showAccount(name:String) { accountFilter=name; home() }
    fun periodLabel(daily:Boolean=dayMode)=if(daily)selectedDay.heading(today) else
        if(month==YearMonth.from(today))"本月" else if(month.year==today.year)"${month.monthValue}月" else "${month.year}年${month.monthValue}月"
    var busy by mutableStateOf(false)
    var progress by mutableStateOf("")
    var query by mutableStateOf("")
    var statPeriod by mutableIntStateOf(2)
    var statDay by mutableStateOf(LocalDate.now())
    var rangeStart by mutableStateOf(LocalDate.now().withDayOfMonth(1))
    var rangeEnd by mutableStateOf(LocalDate.now())
    fun reportSpec()=reportRange(statPeriod,statDay,rangeStart,rangeEnd,today)
    var simulationId by mutableStateOf("com.tencent.mm")
    var selectingSource by mutableStateOf(false)
    fun sourcesForTest(test:Boolean=false) { selectingSource=test;push(Page.SOURCES) }
    var statIncome by mutableStateOf(false)
    var byChannel by mutableStateOf(false)
    var category by mutableStateOf("")
    var previewTheme by mutableIntStateOf(0)
    fun themes() { previewTheme=options.theme;push(Page.THEMES) }
    fun applyTheme() { options.theme=previewTheme;host.tick++;back() }
    fun search() {query="";searchFilter=0;startTyping=true;push(Page.SEARCH)}
    fun push(p: Page) { if(page!=p) stack.add(p) }
    fun back() {
        if(page==Page.EDIT) { draft=null;edit=null }
        if(page==Page.SEARCH){query="";startTyping=false}
        if(page==Page.BILLS)billQuery=""
        if(page==Page.TRANSFER) transfer=TransferState()
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else tab=Page.HOME
    }
    var returnTop by mutableStateOf<Page?>(null)
    fun home() {
        stack.clear()
        query="";billQuery="";startTyping=false
        tab=Page.HOME
        returnTop=Page.HOME
        draft=null
        edit=null
        transfer=TransferState()
    }
    fun selectTab(page: Page) {
        if(page !in tabs) {push(page);return}
        if(page==tab) { returnTop=page; return }
        returnTop=null
        if(page==Page.STATS) statDay=if(dayMode)selectedDay else if(month==YearMonth.now()) today else month.atDay(1)
        if(page==Page.CALENDAR && YearMonth.from(selectedDay)!=month) selectedDay=month.atDay(1)
        tab=page
    }
    fun detail(e: Entry) { focus=e.id; push(Page.DETAIL) }
    fun editor(e: Entry?=null, d: LocalDate=if(page==Page.CALENDAR || (dayMode && page in listOf(Page.HOME,Page.BILLS)))selectedDay else today) {
        edit=e; createDate=d.coerceAtMost(today)
        draft=EntryDraft(e,createDate).also { if(e==null) it.account.value=when(page){
            Page.ACCOUNT ->accountName
            Page.HOME,Page.BILLS,Page.CALENDAR ->accountFilter
            else ->""
        } }
        push(Page.EDIT)
    }
    fun amount(v: Long) = if (masked) "••••" else money(v)
    fun toast(s: String) = host.toast(s)
    fun intent(i: Intent) { try { host.startActivity(i) } catch (_: Exception){ toast("无法打开该页面，请在系统设置中搜索对应选项") } }
    fun runTask(label: String="", task: suspend ()->Unit) {
        if (busy) return
        progress=label
        busy=true
        scope.launch {
            try { task() }
            catch(e: CancellationException) { throw e }
            catch(e: DataWarning) { toast(e.message ?: "无法完成操作") }
            catch(e: ArchiveVersionException) { toast(e.message ?: "请更新应用") }
            catch(_: AEADBadTagException) { toast("密码不正确或文件受损，原账本未改动") }
            catch(_: java.io.IOException) { toast("无法读写文件，请检查空间与目录权限") }
            catch(_: IllegalArgumentException) { toast("格式或内容不符合要求，请核对后重试") }
            catch(_: Exception) { toast("操作未完成，请检查数据和可用空间") }
            finally { busy=false; progress="" }
        }
    }
}

@Composable fun LedgerRoot(n: Navigator) {
    val state by n.repo.state.collectAsStateWithLifecycle()
    val tick=LocalTick.current
    val version = remember(tick) { LocalDate.now() }
    LaunchedEffect(version) {
        while(isActive) {
            val current=LocalDate.now()
            if (n.today!=current) {
                if (n.selectedDay==n.today || (!n.dayMode && n.page!=Page.CALENDAR &&
                    n.month==YearMonth.from(n.today) && n.month!=YearMonth.from(current))) n.setDate(current)
                if (n.statDay==n.today) n.statDay=current
                n.today=current
            }
            delay(30000)
        }
    }
    BackHandler(n.busy || n.stack.isNotEmpty() || n.tab!=Page.HOME) { if(!n.busy)n.back() }
    val content=state
    ReportDrawnWhen { content !is VaultState.Loading }
    when(content) {
        VaultState.Loading -> Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){ Mark(74) }
        is VaultState.Blocked -> TransferPage(content.reason)
        is VaultState.Open -> CompositionLocalProvider(LocalBook provides content.ledger) {
            val saved=rememberSaveableStateHolder()
            // Keep a list in place when opening a receipt. A newly opened list starts fresh.
            val activePages=n.stack.toSet()
            LaunchedEffect(activePages){
                Page.entries.filter { it !in tabs && it !in activePages }.forEach {saved.removeState(it.name)}
            }
            LaunchedEffect(content.ledger,n.accountFilter) {
                if(n.accountFilter.isNotEmpty() && content.ledger.balances.none {it.name==n.accountFilter}) n.accountFilter=""
            }
            NavigationFrame(n.page in tabs) { modifier ->
                PageMotion(n.page,modifier) {
                    val page=n.page
                    saved.SaveableStateProvider(page.name) {
                    when(page) {
                        Page.HOME -> Home()
                        Page.THEMES -> ThemeGallery()
                        Page.STATS -> Stats()
                        Page.CALENDAR -> CalendarPage()
                        Page.ACCOUNTS -> AccountsPage()
                        Page.ACCOUNT -> AccountPage()
                        Page.SETTINGS -> SettingsPage()
                        Page.AUTO -> AutoPage()
                        Page.BANK_CHECK -> BankCheckPage()
                        Page.SOURCES -> SourcesPage()
                        Page.EVENING -> EveningPage()
                        Page.TRANSFER -> TransferPage()
                        Page.EDIT -> Editor()
                        Page.DETAIL -> Detail()
                        Page.BILLS, Page.SEARCH, Page.PENDING, Page.TRASH, Page.CATEGORY -> EntriesPage(n.page)
                        Page.BUDGET -> BudgetPage()
                        Page.RULES -> RulesPage()
                        Page.GUIDE -> GuidePage()
                        Page.SIMULATE -> SimulatePage()
                    }
                    }
                }
            }
            if(!n.busy && n.host.picker==null) n.host.digestDay?.let { day->
                DailyDigest(day) { n.host.digestDay=null }
            }
        }
    }
    n.host.picker?.let { request -> key(request) { PickerSheet(request) { n.host.picker=null } } }
    if(n.busy) {
        androidx.compose.ui.window.Dialog(onDismissRequest={}) {
            Surface(shape=RoundedCornerShape(24.dp),color=ink.paper) {
                Column(Modifier.padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    CircularProgressIndicator(Modifier.size(30.dp),strokeWidth=3.dp)
                    if(n.progress.isNotBlank()) {
                        Gap(15); Txt(n.progress,15,ink.text,FontWeight.SemiBold,lines=2,center=true)
                        Gap(4); Txt("仅在本机处理，请稍候",12,ink.faint,lines=2,center=true)
                    }
                }
            }
        }
    }
}
