package dev.shibin.remote

import android.view.KeyEvent.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.math.abs

private val apps = linkedMapOf(
    "Netflix" to "netflix://",
    "YouTube" to "https://www.youtube.com/",
    "Prime Video" to "https://app.primevideo.com/",
    "Disney+" to "https://www.disneyplus.com/",
    "Tubi" to "https://tubitv.com/",
    "JioHotstar" to "https://www.hotstar.com/in",
    "Sony LIV" to "https://www.sonyliv.com/",
    "ZEE5" to "https://www.zee5.com/",
    "Sun NXT" to "https://www.sunnxt.com/",
    "aha" to "https://www.aha.video/",
    "ManoramaMAX" to "https://www.manoramamax.com/",
    "Spotify" to "https://open.spotify.com/",
    "Plex" to "https://app.plex.tv/"
)

private val LocalKeySize = compositionLocalOf { 52.dp }

private val sources = listOf(
    "HDMI 1" to KEYCODE_TV_INPUT_HDMI_1, "HDMI 2" to KEYCODE_TV_INPUT_HDMI_2,
    "HDMI 3" to KEYCODE_TV_INPUT_HDMI_3, "HDMI 4" to KEYCODE_TV_INPUT_HDMI_4,
    "Live TV" to KEYCODE_TV, "AV" to KEYCODE_TV_INPUT_COMPOSITE_1
)

@Composable
private fun PadKey(icon: ImageVector, label: String, modifier: Modifier = Modifier.size(LocalKeySize.current),
                   color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
                   repeat: Boolean = false, action: () -> Unit) {
    val events = remember { MutableInteractionSource() }
    val down by events.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .86f else 1f, spring(.55f, 650f))
    val haptic = LocalHapticFeedback.current
    val invoke by rememberUpdatedState(action)
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(down) {
        if (down && repeat) {
            held = false
            delay(380)
            held = true
            while (true) {
                invoke()
                delay(130)
            }
        }
    }
    Surface(onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        if (!held) action()
        held = false
    }, modifier = modifier.scale(scale), shape = RoundedCornerShape(if (down) 35 else 50),
        color = color,
        contentColor = if (color == Color.Transparent) LocalContentColor.current else contentColorFor(color),
        interactionSource = events) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(LocalKeySize.current * .48f)) }
    }
}

@Composable
private fun DirectionPad(model: TvModel, size: Dp, touch: Boolean) {
    val palette = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Box(Modifier.size(size).clip(CircleShape).background(palette.primaryContainer),
        contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides palette.onPrimaryContainer) {
            if (touch) {
                Box(Modifier.fillMaxSize().clickable(onClickLabel = "OK") { model.key(KEYCODE_DPAD_CENTER) }
                    .pointerInput(model) {
                        var x = 0f
                        var y = 0f
                        val step = 36.dp.toPx()
                        detectDragGestures(onDragStart = { x = 0f; y = 0f }) { change, delta ->
                            change.consume()
                            x += delta.x
                            y += delta.y
                            if (maxOf(abs(x), abs(y)) >= step) {
                                model.key(if (abs(x) > abs(y)) {
                                    if (x > 0) KEYCODE_DPAD_RIGHT else KEYCODE_DPAD_LEFT
                                } else if (y > 0) KEYCODE_DPAD_DOWN else KEYCODE_DPAD_UP)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                x = 0f
                                y = 0f
                            }
                        }
                    }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Swipe, null)
                        Text("Swipe • Tap OK")
                    }
                }
            } else {
                @Composable fun arrow(icon: ImageVector, name: String, align: Alignment, id: Int) {
                    PadKey(icon, name, Modifier.align(align).size(size * .31f), Color.Transparent, true) {
                        model.key(id)
                    }
                }
                arrow(Icons.Rounded.KeyboardArrowUp, "Up", Alignment.TopCenter, KEYCODE_DPAD_UP)
                arrow(Icons.Rounded.KeyboardArrowDown, "Down", Alignment.BottomCenter, KEYCODE_DPAD_DOWN)
                arrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left", Alignment.CenterStart, KEYCODE_DPAD_LEFT)
                arrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right", Alignment.CenterEnd, KEYCODE_DPAD_RIGHT)
                Button({ model.key(KEYCODE_DPAD_CENTER) }, Modifier.size(size * .38f),
                    contentPadding = PaddingValues(0.dp)) { Text("OK", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            }
        }
    }
}

@Composable
private fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Rocker(label: String, up: ImageVector, down: ImageVector, plus: () -> Unit, minus: () -> Unit) {
    Column(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        horizontalAlignment = Alignment.CenterHorizontally) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSecondaryContainer) {
            PadKey(up, "$label up", Modifier.size(LocalKeySize.current + 16.dp, LocalKeySize.current - 4.dp), Color.Transparent, true, plus)
            Text(label, style = MaterialTheme.typography.labelMedium)
            PadKey(down, "$label down", Modifier.size(LocalKeySize.current + 16.dp, LocalKeySize.current - 4.dp), Color.Transparent, true, minus)
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun RemotePanel(model: TvModel, tv: Tv?, theme: String, change: (String) -> Unit) {
    var sheet by rememberSaveable { mutableStateOf("") }
    var layout by remember { mutableStateOf(model.prefs.getString("layout", "Classic")) }
    var touch by remember { mutableStateOf(model.prefs.getBoolean("touchpad", false)) }
    fun useTouchpad(enabled: Boolean) {
        touch = enabled
        model.prefs.edit().putBoolean("touchpad", enabled).apply()
    }
    var favorites by remember { mutableStateOf(model.prefs.getString("apps", null)?.split("|")
        ?.filter { it in apps } ?: apps.keys.take(5)) }
    val palette = MaterialTheme.colorScheme
    val full = layout == "Full"
    val compact = layout == "Compact"
    BoxWithConstraints {
        val extra = minOf((maxHeight - 740.dp) / 12, (maxWidth - 340.dp) / 6).coerceIn(0.dp, 10.dp)
        val keySize = 52.dp + extra
        val padSize by animateDpAsState((if (compact) 220.dp else if (full) 162.dp else 188.dp) + extra * 3)
        CompositionLocalProvider(LocalKeySize provides keySize) {
            Page(tight = maxHeight < 720.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(model::stop, Modifier.weight(1f), shape = RoundedCornerShape(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Tv, null, tint = palette.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tv?.name.orEmpty(), maxLines = 1, style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold)
                                Text("●  Connected", color = palette.primary, style = MaterialTheme.typography.labelMedium)
                            }
                            Icon(Icons.Rounded.ExpandMore, "Switch TV")
                        }
                    }
                    IconButton({ sheet = "Personalise" }) { Icon(Icons.Rounded.Tune, "Personalise") }
                }
                Strip {
                    PadKey(Icons.Rounded.PowerSettingsNew, "Power", color = palette.errorContainer) { model.key(KEYCODE_POWER) }
                    PadKey(Icons.AutoMirrored.Rounded.Input, "Input") { sheet = "Inputs" }
                    PadKey(Icons.Rounded.Search, "Search") { model.key(KEYCODE_SEARCH) }
                    PadKey(Icons.Rounded.Settings, "TV settings") { model.key(KEYCODE_SETTINGS) }
                }
                DirectionPad(model, padSize, touch)
                Strip {
                    PadKey(Icons.AutoMirrored.Rounded.Undo, "Back") { model.key(KEYCODE_BACK) }
                    PadKey(Icons.Rounded.Home, "Home", Modifier.size(keySize + 36.dp, keySize), palette.tertiaryContainer) {
                        model.key(KEYCODE_HOME)
                    }
                    PadKey(Icons.Rounded.Menu, "Menu") { model.key(KEYCODE_MENU) }
                }
                Strip {
                    Rocker("VOL", Icons.Rounded.Add, Icons.Rounded.Remove,
                        { model.key(KEYCODE_VOLUME_UP) }, { model.key(KEYCODE_VOLUME_DOWN) })
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PadKey(Icons.AutoMirrored.Rounded.VolumeOff, "Mute") { model.key(KEYCODE_VOLUME_MUTE) }
                        TextButton({ sheet = "Numbers" }) { Text("123", fontSize = 18.sp) }
                    }
                    Rocker("CH", Icons.Rounded.KeyboardArrowUp, Icons.Rounded.KeyboardArrowDown,
                        { model.key(KEYCODE_CHANNEL_UP) }, { model.key(KEYCODE_CHANNEL_DOWN) })
                }
                Strip {
                    PadKey(Icons.Rounded.FastRewind, "Rewind") { model.key(KEYCODE_MEDIA_REWIND) }
                    PadKey(Icons.Rounded.PlayArrow, "Play or pause", color = palette.primaryContainer) {
                        model.key(KEYCODE_MEDIA_PLAY_PAUSE)
                    }
                    PadKey(Icons.Rounded.FastForward, "Fast forward") { model.key(KEYCODE_MEDIA_FAST_FORWARD) }
                    PadKey(Icons.Rounded.MoreHoriz, "More") { sheet = "More" }
                }
                AnimatedVisibility(!compact) {
                    Column(verticalArrangement = Arrangement.spacedBy(extra * .65f)) {
                        val shortcuts = if (full) favorites.take(5) + "Apps" else favorites.take(4)
                        for (line in shortcuts.chunked(if (full) 3 else 2)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                line.forEach { name ->
                                    FilledTonalButton({
                                        val link = apps[name]
                                        if (link == null) sheet = "Apps" else model.open(link)
                                    }, Modifier.weight(1f).heightIn(min = keySize - 4.dp), contentPadding = PaddingValues(4.dp)) {
                                        Text(name, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (sheet.isNotEmpty()) {
        ModalBottomSheet(onDismissRequest = { sheet = "" }) {
            Page {
                Text(sheet, style = MaterialTheme.typography.headlineSmall)
                when (sheet) {
                    "Inputs" -> {
                        FilledTonalButton({ model.key(KEYCODE_TV_INPUT); sheet = "" }, Modifier.fillMaxWidth()) {
                            Text("Try TV input menu")
                        }
                        for (pair in sources.chunked(2)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((label, key) in pair) {
                                    Button({ model.key(key); sheet = "" }, Modifier.weight(1f)) { Text(label) }
                                }
                            }
                        }
                        Text("Some TVs ignore input buttons. Open Home and use the arrows to find Inputs or Sources.",
                            style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton({ model.key(KEYCODE_HOME); sheet = "" }, Modifier.fillMaxWidth()) {
                            Text("Go to TV Home")
                        }
                    }
                    "Personalise" -> {
                        Strip {
                            for (option in listOf("Compact", "Classic", "Full")) {
                                FilterChip(layout == option, {
                                    layout = option
                                    model.prefs.edit().putString("layout", option).apply()
                                }, { Text(option) })
                            }
                        }
                        Text("Appearance")
                        for (line in listOf("System", "Light", "Dark", "AMOLED").chunked(2)) {
                            Strip {
                                line.forEach { option ->
                                    FilterChip(theme == option, { change(option) }, { Text(option) })
                                }
                            }
                        }
                        Strip {
                            Text("Touchpad")
                            Switch(touch, ::useTouchpad)
                        }
                        FilledTonalButton({ sheet = "Shortcuts" }) { Text("Edit app shortcuts") }
                    }
                    "Numbers" -> {
                        for (line in listOf("123", "456", "789", " 0 ")) {
                            Strip {
                                for (c in line) if (c != ' ') {
                                    FilledTonalButton({ model.key(KEYCODE_0 + c.digitToInt()) }) { Text("$c") }
                                }
                            }
                        }
                        Button({ model.key(KEYCODE_DPAD_CENTER); sheet = "" }) { Text("OK") }
                    }
                    "Keyboard" -> {
                        var text by remember { mutableStateOf("") }
                        Text("Select a text field on your TV first.")
                        OutlinedTextField(text, { text = it.take(500) }, label = { Text("Type on TV") })
                        Button({ model.type(text); sheet = "" }, enabled = text.isNotEmpty()) { Text("Send") }
                    }
                    "Apps", "Shortcuts" -> {
                        val editing = sheet == "Shortcuts"
                        if (editing) Text("Choose up to five apps in display order.")
                        for (line in apps.keys.chunked(2)) {
                            Strip {
                                line.forEach { name ->
                                    if (editing) FilterChip(name in favorites, {
                                        favorites = if (name in favorites) favorites - name else favorites + name
                                        model.prefs.edit().putString("apps", favorites.joinToString("|")).apply()
                                    }, { Text(name) }, enabled = name in favorites || favorites.size < 5)
                                    else FilledTonalButton({ model.open(apps.getValue(name)); sheet = "" }) { Text(name) }
                                }
                            }
                        }
                    }
                    else -> {
                        Strip {
                            for ((label, code) in listOf("Red" to 183, "Green" to 184, "Yellow" to 185, "Blue" to 186)) {
                                TextButton({ model.key(code) }, contentPadding = PaddingValues(4.dp)) { Text(label) }
                            }
                        }
                        Strip {
                            for (name in listOf("Keyboard", "Apps", "Numbers")) {
                                TextButton({ sheet = name }) { Text(name) }
                            }
                        }
                        Strip {
                            PadKey(Icons.Rounded.SkipPrevious, "Previous") { model.key(KEYCODE_MEDIA_PREVIOUS) }
                            PadKey(Icons.Rounded.Stop, "Stop") { model.key(KEYCODE_MEDIA_STOP) }
                            PadKey(Icons.Rounded.SkipNext, "Next") { model.key(KEYCODE_MEDIA_NEXT) }
                        }
                        Strip {
                            TextButton({ model.key(KEYCODE_GUIDE) }) { Text("Guide") }
                            TextButton({ model.key(KEYCODE_INFO) }) { Text("Info") }
                            TextButton({ model.key(KEYCODE_CAPTIONS) }) { Text("Captions") }
                        }
                        Button({ useTouchpad(!touch); sheet = "" }) { Text(if (touch) "Use D-pad" else "Use touchpad") }
                    }
                }
                TextButton({ sheet = "" }) { Text("Done") }
            }
        }
    }
}
