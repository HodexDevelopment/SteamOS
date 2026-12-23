package com.hodex.steamos

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

data class DeckGame(
    val id: String,
    val title: String,
    val subtitle: String,
    val accentColor: Color,
    val secondaryColor: Color,
    val packageName: String = "",
    val shortcutUri: String = "",
    val coverUri: String = "",
    val heroUri: String = ""
)

class MainActivity : ComponentActivity() {
    private lateinit var deckAudio: DeckAudio
    private var onKeyTrigger: ((Int) -> Boolean)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deckAudio = DeckAudio(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            SteamOSApp(
                audio = deckAudio,
                registerKeyHandler = { handler -> onKeyTrigger = handler },
                onExitLauncher = {
                    val home = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    startActivity(home)
                }
            )
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (onKeyTrigger?.invoke(keyCode) == true) return true
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
fun SteamOSApp(
    audio: DeckAudio,
    registerKeyHandler: ((Int) -> Boolean) -> Unit,
    onExitLauncher: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE) }

    var showBoot by remember { mutableStateOf(true) }
    var leftDrawerOpen by remember { mutableStateOf(false) }
    var rightDrawerOpen by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("HOME") }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var showBindDialog by remember { mutableStateOf(false) }
    var showCustomizeDialog by remember { mutableStateOf(false) }

    val defaultGames = remember {
        listOf(
            DeckGame("rdr2", "Red Dead Redemption 2", "WINLATOR MALI • VULKAN", Color(0xFFB71C1C), Color(0xFF1B0909)),
            DeckGame("gtav", "Grand Theft Auto V", "ANDROID PORT • 60 FPS", Color(0xFF1B5E20), Color(0xFF0A190C)),
            DeckGame("cuphead", "Cuphead", "ANDROID PORT • 120 FPS", Color(0xFFE65100), Color(0xFF1F1205))
        )
    }

    var games by remember {
        mutableStateOf(
            defaultGames.map { g ->
                g.copy(
                    packageName = prefs.getString("${g.id}_pkg", "") ?: "",
                    shortcutUri = prefs.getString("${g.id}_uri", "") ?: "",
                    coverUri = prefs.getString("${g.id}_cover", "") ?: "",
                    heroUri = prefs.getString("${g.id}_hero", "") ?: ""
                )
            }
        )
    }

    fun updateGame(index: Int, updated: DeckGame) {
        val list = games.toMutableList()
        list[index] = updated
        games = list
        prefs.edit()
            .putString("${updated.id}_pkg", updated.packageName)
            .putString("${updated.id}_uri", updated.shortcutUri)
            .putString("${updated.id}_cover", updated.coverUri)
            .putString("${updated.id}_hero", updated.heroUri)
            .apply()
    }

    fun launchSelectedGame(game: DeckGame) {
        audio.playLaunch()
        try {
            if (game.shortcutUri.isNotEmpty()) {
                val intent = Intent.parseUri(game.shortcutUri, Intent.URI_INTENT_SCHEME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            }
            if (game.packageName.isNotEmpty()) {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(game.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    return
                }
            }
            showBindDialog = true
        } catch (e: Exception) {
            Toast.makeText(context, "Ошибка запуска: привяжи приложение заново", Toast.LENGTH_SHORT).show()
            showBindDialog = true
        }
    }

    LaunchedEffect(games, selectedIndex, leftDrawerOpen, rightDrawerOpen, showBoot) {
        registerKeyHandler { keyCode ->
            if (showBoot) {
                showBoot = false
                return@registerKeyHandler true
            }
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!leftDrawerOpen && !rightDrawerOpen && selectedIndex > 0) {
                        selectedIndex--
                        audio.playNav()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!leftDrawerOpen && !rightDrawerOpen && selectedIndex < games.lastIndex) {
                        selectedIndex++
                        audio.playNav()
                    }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                    if (!leftDrawerOpen && !rightDrawerOpen) {
                        launchSelectedGame(games[selectedIndex])
                    }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> {
                    audio.playDrawer()
                    showCustomizeDialog = true
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    audio.playDrawer()
                    showBindDialog = true
                    true
                }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    if (leftDrawerOpen || rightDrawerOpen || showBindDialog || showCustomizeDialog) {
                        leftDrawerOpen = false
                        rightDrawerOpen = false
                        showBindDialog = false
                        showCustomizeDialog = false
                        audio.playNav()
                    }
                    true
                }
                else -> false
            }
        }
    }

    var currentTime by remember { mutableStateOf("") }
    var batteryPct by remember { mutableIntStateOf(100) }
    var batteryTemp by remember { mutableFloatStateOf(34.0f) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (batIntent != null) {
                val level = batIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = batIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) batteryPct = (level * 100) / scale
                val temp = batIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 340)
                batteryTemp = temp / 10f
            }
            delay(3000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E141B))
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, dragAmount ->
                    if (dragAmount > 55f && !leftDrawerOpen && !rightDrawerOpen) {
                        leftDrawerOpen = true
                        audio.playDrawer()
                    } else if (dragAmount < -55f && !rightDrawerOpen && !leftDrawerOpen) {
                        rightDrawerOpen = true
                        audio.playDrawer()
                    }
                }
            }
    ) {
        val currentGame = games[selectedIndex]

        // Crossfade Hero Background
        Crossfade(
            targetState = currentGame,
            animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
            label = "heroCrossfade"
        ) { game ->
            Box(modifier = Modifier.fillMaxSize()) {
                if (game.heroUri.isNotEmpty()) {
                    AsyncImage(
                        model = Uri.parse(game.heroUri),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.55f)
                            .blur(6.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        game.accentColor.copy(alpha = 0.48f),
                                        game.secondaryColor,
                                        Color(0xFF0E141B)
                                    ),
                                    radius = 1200f
                                )
                            )
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x660E141B),
                                    Color(0xAA0E141B),
                                    Color(0xF50E141B)
                                )
                            )
                        )
                )
            }
        }

        // Top SteamOS Status Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 28.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.steam_logo),
                    contentDescription = "SteamOS",
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (activeTab == "HOME") "HOME" else "LIBRARY",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0x33FFFFFF))
                    .clickable {
                        rightDrawerOpen = !rightDrawerOpen
                        audio.playDrawer()
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Wifi, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text(
                    text = "${"%.1f".format(batteryTemp)}°C",
                    color = if (batteryTemp > 41f) Color(0xFFFF6E40) else Color(0xFF81C784),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(text = "$batteryPct%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(text = currentTime, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Main Carousel Area
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 56.dp, bottom = 52.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "RECENT GAMES",
                color = Color(0xAAFFFFFF),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                modifier = Modifier.padding(start = 36.dp, bottom = 10.dp)
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(games) { index, game ->
                    val isSelected = index == selectedIndex
                    val scale by animateFloatAsState(
                        targetValue = if (isSelected) 1.08f else 0.95f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
                        label = "cardSpring"
                    )

                    val pulseTransition = rememberInfiniteTransition(label = "focusPulse")
                    val borderAlpha by pulseTransition.animateFloat(
                        initialValue = 0.65f,
                        targetValue = 1.0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(900),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "alphaPulse"
                    )

                    Box(
                        modifier = Modifier
                            .scale(scale)
                            .width(156.dp)
                            .height(228.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A2029))
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        BorderStroke(3.dp, Color.White.copy(alpha = borderAlpha)),
                                        RoundedCornerShape(8.dp)
                                    )
                                } else {
                                    Modifier.border(BorderStroke(1.dp, Color(0x22FFFFFF)), RoundedCornerShape(8.dp))
                                }
                            )
                            .clickable {
                                if (selectedIndex == index) {
                                    launchSelectedGame(game)
                                } else {
                                    selectedIndex = index
                                    audio.playNav()
                                }
                            }
                    ) {
                        if (game.coverUri.isNotEmpty()) {
                            AsyncImage(
                                model = Uri.parse(game.coverUri),
                                contentDescription = game.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(game.accentColor, Color(0xFF12171F))
                                        )
                                    )
                                    .padding(14.dp),
                                contentAlignment = Alignment.BottomStart
                            ) {
                                Text(
                                    text = game.title,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 20.sp
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Selected Game Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentGame.title,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (currentGame.packageName.isNotEmpty() || currentGame.shortcutUri.isNotEmpty())
                            "${currentGame.subtitle} • READY TO PLAY"
                        else
                            "${currentGame.subtitle} • TAP «BIND» TO LINK APP",
                        color = Color(0x99FFFFFF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { launchSelectedGame(currentGame) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF59BF40)),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("PLAY", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            audio.playDrawer()
                            showBindDialog = true
                        },
                        border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("BIND", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            audio.playDrawer()
                            showCustomizeDialog = true
                        },
                        border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ART / AUDIO", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Bottom SteamOS Prompt Bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xCC0B0F14))
                .padding(horizontal = 24.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x26FFFFFF))
                    .clickable {
                        leftDrawerOpen = !leftDrawerOpen
                        rightDrawerOpen = false
                        audio.playDrawer()
                    }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.steam_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("STEAM MENU", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                PromptBadge("A", "PLAY")
                PromptBadge("X", "BIND APP")
                PromptBadge("Y", "CUSTOMIZE")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        rightDrawerOpen = !rightDrawerOpen
                        leftDrawerOpen = false
                        audio.playDrawer()
                    }
                ) {
                    PromptBadge("•••", "QUICK ACCESS")
                }
            }
        }

        // Scrim overlay when drawers are open
        if (leftDrawerOpen || rightDrawerOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000))
                    .clickable {
                        leftDrawerOpen = false
                        rightDrawerOpen = false
                        audio.playNav()
                    }
            )
        }

        // Left Steam Menu Drawer
        AnimatedVisibility(
            visible = leftDrawerOpen,
            enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(260, easing = FastOutSlowInEasing)),
            exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(220))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(270.dp)
                    .background(Color(0xF5151C24))
                    .padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.steam_logo),
                            contentDescription = null,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("SteamOS", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    DrawerMenuItem(Icons.Default.Home, "Home", activeTab == "HOME") {
                        activeTab = "HOME"
                        leftDrawerOpen = false
                        audio.playNav()
                    }
                    DrawerMenuItem(Icons.Default.SportsEsports, "Library (3 Games)", activeTab == "LIBRARY") {
                        activeTab = "LIBRARY"
                        leftDrawerOpen = false
                        audio.playNav()
                    }
                    DrawerMenuItem(Icons.Default.Tune, "Customize Art & Audio", false) {
                        leftDrawerOpen = false
                        showCustomizeDialog = true
                        audio.playNav()
                    }
                }

                DrawerMenuItem(Icons.Default.ExitToApp, "Exit to POCO Desktop", false) {
                    audio.playNav()
                    onExitLauncher()
                }
            }
        }

        // Right Quick Settings Drawer
        AnimatedVisibility(
            visible = rightDrawerOpen,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(260, easing = FastOutSlowInEasing)),
            exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(220))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(290.dp)
                    .background(Color(0xF5151C24))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("QUICK SETTINGS", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                HorizontalDivider(color = Color(0x22FFFFFF))

                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2631)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("POCO X7 PRO TELEMETRY", color = Color(0x99FFFFFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("SoC: Dimensity 8400 Ultra", color = Color.White, fontSize = 13.sp)
                        Text("Battery Level: $batteryPct%", color = Color.White, fontSize = 13.sp)
                        Text(
                            text = "Battery Temp: ${"%.1f".format(batteryTemp)}°C ${if (batteryTemp > 41f) "(HOT!)" else "(SAFE)"}",
                            color = if (batteryTemp > 41f) Color(0xFFFF6E40) else Color(0xFF81C784),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = "Tip: Keep battery below 41°C during RDR2 sessions in Winlator to prevent degradation.",
                    color = Color(0x88FFFFFF),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        // Dialog: Bind App or Winlator Shortcut
        if (showBindDialog) {
            BindAppDialog(
                game = currentGame,
                prefs = prefs,
                onDismiss = { showBindDialog = false },
                onBindPackage = { pkg ->
                    updateGame(selectedIndex, currentGame.copy(packageName = pkg, shortcutUri = ""))
                    showBindDialog = false
                    Toast.makeText(context, "Привязано к ${currentGame.title}!", Toast.LENGTH_SHORT).show()
                },
                onBindShortcut = { uri ->
                    updateGame(selectedIndex, currentGame.copy(shortcutUri = uri, packageName = ""))
                    showBindDialog = false
                    Toast.makeText(context, "Ярлык привязан к ${currentGame.title}!", Toast.LENGTH_SHORT).show()
                }
            )
        }

        // Dialog: Customize Cover, Hero, Boot Video & Sounds
        if (showCustomizeDialog) {
            CustomizeDialog(
                game = currentGame,
                prefs = prefs,
                onDismiss = { showCustomizeDialog = false },
                onUpdateGame = { updated -> updateGame(selectedIndex, updated) }
            )
        }

        // Steam Deck OLED Boot Animation Overlay
        AnimatedVisibility(
            visible = showBoot,
            exit = fadeOut(animationSpec = tween(550))
        ) {
            BootOverlay(
                prefs = prefs,
                audio = audio,
                onFinished = { showBoot = false }
            )
        }
    }
}

@Composable
fun BootOverlay(
    prefs: android.content.SharedPreferences,
    audio: DeckAudio,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val customBootVideo = remember { prefs.getString("custom_boot_video", null) }

    val pulse = rememberInfiniteTransition(label = "bootLogo")
    val logoScale by pulse.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(animation = tween(1200), repeatMode = RepeatMode.Reverse),
        label = "logoScale"
    )

    LaunchedEffect(Unit) {
        audio.playBoot()
        if (customBootVideo == null) {
            delay(2400L)
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { onFinished() },
        contentAlignment = Alignment.Center
    ) {
        if (customBootVideo != null) {
            val exoPlayer = remember {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(Uri.parse(customBootVideo)))
                    prepare()
                    playWhenReady = true
                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) onFinished()
                        }
                    })
                }
            }
            DisposableEffect(Unit) {
                onDispose { exoPlayer.release() }
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(id = R.drawable.steam_logo),
                    contentDescription = "SteamOS Boot",
                    modifier = Modifier
                        .size(110.dp)
                        .scale(logoScale)
                        .clip(CircleShape)
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "SteamOS",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

@Composable
fun BindAppDialog(
    game: DeckGame,
    prefs: android.content.SharedPreferences,
    onDismiss: () -> Unit,
    onBindPackage: (String) -> Unit,
    onBindShortcut: (String) -> Unit
) {
    val context = LocalContext.current
    val pm = context.packageManager

    val installedApps = remember {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        pm.queryIntentActivities(mainIntent, 0)
            .map { info ->
                val label = info.loadLabel(pm).toString()
                val pkg = info.activityInfo.packageName
                label to pkg
            }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }

    val pinnedShortcuts = remember {
        prefs.getStringSet("pinned_shortcuts", emptySet())?.mapNotNull { raw ->
            val parts = raw.split("|||")
            if (parts.size == 2) parts[0] to parts[1] else null
        } ?: emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A2029),
        title = {
            Text("Привязать к «${game.title}»", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            LazyColumn(modifier = Modifier.height(250.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pinnedShortcuts.isNotEmpty()) {
                    item {
                        Text("ЯРЛЫКИ WINLATOR / СИСТЕМЫ:", color = Color(0xFF64B5F6), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    items(pinnedShortcuts) { (label, uri) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF252E3B))
                                .clickable { onBindShortcut(uri) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Shortcut, contentDescription = null, tint = Color(0xFF64B5F6))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                item {
                    Text("УСТАНОВЛЕННЫЕ ПРИЛОЖЕНИЯ:", color = Color(0x99FFFFFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                items(installedApps) { (label, pkg) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF222A35))
                            .clickable { onBindPackage(pkg) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(pkg, color = Color(0x66FFFFFF), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ЗАКРЫТЬ", color = Color.White)
            }
        }
    )
}

@Composable
fun CustomizeDialog(
    game: DeckGame,
    prefs: android.content.SharedPreferences,
    onDismiss: () -> Unit,
    onUpdateGame: (DeckGame) -> Unit
) {
    val context = LocalContext.current

    fun persistUri(uri: Uri?) {
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            persistUri(uri)
            onUpdateGame(game.copy(coverUri = uri.toString()))
        }
    }

    val heroPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            persistUri(uri)
            onUpdateGame(game.copy(heroUri = uri.toString()))
        }
    }

    val bootVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            persistUri(uri)
            prefs.edit().putString("custom_boot_video", uri.toString()).apply()
            Toast.makeText(context, "Boot Video Steam Deck установлено!", Toast.LENGTH_SHORT).show()
        }
    }

    val navSoundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            persistUri(uri)
            prefs.edit().putString("custom_sound_nav", uri.toString()).apply()
            Toast.makeText(context, "Звук навигации SteamOS установлен!", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A2029),
        title = {
            Text("Оформление SteamOS (${game.title})", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { coverPicker.launch(arrayOf("image/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3544))
                ) {
                    Text("Выбрать вертикальный постер (600x900)", color = Color.White)
                }
                Button(
                    onClick = { heroPicker.launch(arrayOf("image/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3544))
                ) {
                    Text("Выбрать широкий фон (Hero 1920x620)", color = Color.White)
                }
                Button(
                    onClick = { bootVideoPicker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3544))
                ) {
                    Text("Выбрать Boot Video (.mp4 / .webm)", color = Color.White)
                }
                Button(
                    onClick = { navSoundPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3544))
                ) {
                    Text("Выбрать свой звук щелчка (.wav / .ogg)", color = Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ГОТОВО", color = Color(0xFF59BF40), fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun DrawerMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Color.Black else Color.White, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp
        )
    }
}

@Composable
fun PromptBadge(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.White)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text = key, color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, color = Color(0xCCFFFFFF), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
