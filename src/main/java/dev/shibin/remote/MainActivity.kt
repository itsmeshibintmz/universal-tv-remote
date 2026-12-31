package dev.shibin.remote

import android.os.Build
import android.os.Bundle
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*

private const val LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"

class MainActivity : ComponentActivity() {
    private val model by viewModels<TvModel>()
    private var allowed by mutableStateOf(false)
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (it) model.resume()
    }

    override fun onStart() {
        super.onStart()
        allowed = Build.VERSION.SDK_INT < 37 || checkSelfPermission(LOCAL) == PackageManager.PERMISSION_GRANTED
        if (allowed) model.resume()
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.pause()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val screen by model.screen.collectAsState()
            var theme by remember { mutableStateOf(model.prefs.getString("theme", "System") ?: "System") }
            val dark = when (theme) {
                "Light" -> false
                "System" -> isSystemInDarkTheme()
                else -> true
            }
            SideEffect {
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            val colors = when {
                Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(this)
                Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(this)
                dark -> darkColorScheme(primary = Color(0xff99e6d0), primaryContainer = Color(0xff005143))
                else -> lightColorScheme(primary = Color(0xff006b59), primaryContainer = Color(0xffa0f2db))
            }
            val scheme = if (theme == "AMOLED") colors.copy(surface = Color.Black) else colors
            MaterialTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive()) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
                        if (!allowed) {
                            Button({ request.launch(LOCAL) }) { Text("Allow access to nearby TVs") }
                        } else {
                            BackHandler(screen.stage != Stage.PICK) { model.stop() }
                            AnimatedContent(screen.stage, label = "Screen") { stage ->
                                when (stage) {
                                    Stage.PICK -> Picker(model, screen.notice)
                                    Stage.READY -> RemotePanel(model, screen.tv, theme) {
                                        theme = it
                                        model.prefs.edit().putString("theme", it).apply()
                                    }
                                    else -> PairScreen(model, screen)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Page(tight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = if (tight) 6.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (tight) 5.dp else 12.dp), content = content)
}

@Composable
private fun Picker(model: TvModel, notice: String) {
    var ip by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val saved by model.saved.collectAsState()
    val found by model.found.collectAsState()
    val context = LocalContext.current
    val hint by model.discoveryHint.collectAsState()
    DisposableEffect(model) {
        val scan = Discovery(context.getSystemService(android.net.nsd.NsdManager::class.java), model)
        scan.start()
        onDispose { scan.stop() }
    }
    Page {
        Icon(Icons.Rounded.Tv, null, Modifier.size(62.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Choose your TV", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Connect your phone and TV to the same network.")
        if (found.isEmpty() && saved.isEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall)
        if (notice.isNotEmpty()) Text(notice, color = MaterialTheme.colorScheme.error)
        for (tv in (saved + found.values).distinctBy { it.ip }) {
            Card({ model.select(tv) }, Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tv.name, fontWeight = FontWeight.Bold)
                        if (tv.name != tv.ip) Text(tv.ip)
                    }
                    if (tv in saved) TextButton({ model.forget(tv) }) { Text("Forget") }
                    Icon(Icons.Rounded.ChevronRight, null)
                }
            }
        }
        OutlinedTextField(ip, { ip = it.trim().take(15) }, Modifier.fillMaxWidth(),
            label = { Text("TV IP address") }, placeholder = { Text("192.168.1.20") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(20.dp))
        if (ip.isNotBlank() && !validIp(ip)) {
            Text("Use a local IPv4 address, such as 192.168.1.20.", style = MaterialTheme.typography.bodySmall)
        }
        Button({ model.select(Tv(ip)) }, Modifier.fillMaxWidth().height(56.dp), enabled = validIp(ip)) {
            Text("Connect")
        }
    }
}

@Composable
private fun PairScreen(model: TvModel, screen: Screen) {
    var code by remember(screen.attempt) { mutableStateOf("") }
    Page {
        Text(screen.tv?.name.orEmpty(), color = MaterialTheme.colorScheme.primary)
        if (screen.stage == Stage.CODE) {
            Text("Enter the TV code", style = MaterialTheme.typography.headlineMedium)
            Text(screen.notice.ifEmpty { "Use the six characters shown on your TV." })
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(6) {
                    Surface(Modifier.weight(1f).height(60.dp), RoundedCornerShape(14.dp),
                        color = if (it == code.length) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh) {
                        val digit = code.getOrNull(it)
                        Box(contentAlignment = Alignment.Center) { Text(digit?.toString().orEmpty(), fontSize = 24.sp) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            for (line in listOf("ABCDEF", "123", "456", "789", " 0<")) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in line) {
                        val mod = Modifier.weight(1f).height(58.dp)
                        if (c == ' ') Spacer(mod) else FilledTonalButton({
                            if (c == '<') code = code.dropLast(1)
                            else if (code.length < 6) {
                                code += c
                                if (code.length == 6) model.code(code)
                            }
                        }, mod, contentPadding = PaddingValues(0.dp)) {
                            if (c == '<') Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete") else Text("$c", fontSize = 20.sp)
                        }
                    }
                }
            }
        } else {
            CircularProgressIndicator()
            Text(screen.notice.ifEmpty { "Connecting…" })
        }
        TextButton(model::stop) { Text("Cancel") }
    }
}
