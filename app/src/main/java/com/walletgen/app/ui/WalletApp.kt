@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.walletgen.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletgen.app.*
import com.walletgen.app.utils.QRCodeGenerator
import kotlin.math.abs

// ── Colors ─────────────────────────────────────────────────────
private val BG = Color(0xFF0A0E1A)
private val BG_OLED = Color.Black
private val CardBg = Color(0xFF111827)
private val CardBg2 = Color(0xFF1A2235)
private val Blue = Color(0xFF448AFF)
private val Orange = Color(0xFFFF6D00)
private val Red = Color(0xFFFF1744)
private val Yellow = Color(0xFFFFD600)
private val TextPri = Color(0xFFECEFF1)
private val TextSec = Color(0xFF78909C)
private val Border = Color(0xFF1E2D40)
private val SolPurple = Color(0xFF9945FF)

enum class Screen {
    LOCK, SETUP_PIN, HOME, WALLETS, SEND, RECEIVE, GENERATE,
    SETTINGS, WALLET_DETAIL, ADDRESS_BOOK, NETWORK, HISTORY, TX_DETAIL, API_KEYS
}

@Composable
fun WalletApp(viewModel: WalletViewModel, showBiometric: ((()->Unit),(()->Unit))->Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf(Screen.HOME) }
    var selectedWallet by remember { mutableStateOf<Wallet?>(null) }
    var selectedTx by remember { mutableStateOf<Transaction?>(null) }
    var sendFromWallet by remember { mutableStateOf<Wallet?>(null) }
    val Green = AppThemes.getColor(state.themeColor)
    val bg = if (state.isOledMode) BG_OLED else BG

    LaunchedEffect(state.isLocked) {
        if (state.isLocked) screen = if (state.hasPin) Screen.LOCK else Screen.SETUP_PIN
    }

    val snackbarState = remember { SnackbarHostState() }
    LaunchedEffect(state.error) { state.error?.let { snackbarState.showSnackbar(it); viewModel.clearError() } }
    LaunchedEffect(state.successMessage) { state.successMessage?.let { snackbarState.showSnackbar(it); viewModel.clearSuccess() } }

    Scaffold(
        containerColor = bg,
        snackbarHost = { SnackbarHost(snackbarState) },
        bottomBar = {
            if (!state.isLocked && screen !in listOf(Screen.LOCK, Screen.SETUP_PIN, Screen.SEND,
                    Screen.RECEIVE, Screen.WALLET_DETAIL, Screen.ADDRESS_BOOK,
                    Screen.NETWORK, Screen.HISTORY, Screen.TX_DETAIL, Screen.API_KEYS)) {
                AppBottomBar(screen, state, Green) { screen = it }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (screen) {
                Screen.LOCK -> LockScreen(viewModel, state, Green, showBiometric) { screen = Screen.HOME }
                Screen.SETUP_PIN -> SetupPinScreen(viewModel, Green) { screen = Screen.HOME }
                Screen.HOME -> HomeScreen(state, viewModel, Green,
                    onSend = { sendFromWallet = state.activeWallet; screen = Screen.SEND },
                    onReceive = { screen = Screen.RECEIVE },
                    onWalletSwitch = { screen = Screen.WALLETS },
                    onSettings = { screen = Screen.SETTINGS },
                    onHistory = { state.activeWallet?.let { viewModel.loadTransactions(it.id) }; screen = Screen.HISTORY }
                )
                Screen.WALLETS -> WalletsScreen(state, viewModel, Green,
                    onBack = { screen = Screen.HOME },
                    onWalletClick = { w -> selectedWallet = w; viewModel.setActiveWallet(w); screen = Screen.WALLET_DETAIL },
                    onGenerate = { screen = Screen.GENERATE }
                )
                Screen.SEND -> SendScreen(state, viewModel, Green, sendFromWallet ?: state.activeWallet) { screen = Screen.HOME }
                Screen.RECEIVE -> ReceiveScreen(state, Green) { screen = Screen.HOME }
                Screen.GENERATE -> GenerateScreen(viewModel, state, Green) { screen = Screen.WALLETS }
                Screen.SETTINGS -> SettingsScreen(state, viewModel, Green,
                    onBack = { screen = Screen.HOME },
                    onAddressBook = { screen = Screen.ADDRESS_BOOK },
                    onNetwork = { screen = Screen.NETWORK },
                    onApiKeys = { screen = Screen.API_KEYS }
                )
                Screen.WALLET_DETAIL -> WalletDetailScreen(
                    wallet = selectedWallet ?: state.activeWallet!!,
                    state = state, viewModel = viewModel, Green = Green,
                    onBack = { screen = Screen.WALLETS },
                    onSend = { w -> sendFromWallet = w; screen = Screen.SEND },
                    onReceive = { screen = Screen.RECEIVE }
                )
                Screen.ADDRESS_BOOK -> AddressBookScreen(state, viewModel, Green) { screen = Screen.SETTINGS }
                Screen.NETWORK -> NetworkScreen(state, viewModel, Green) { screen = Screen.SETTINGS }
                Screen.HISTORY -> HistoryScreen(state, viewModel, Green,
                    onBack = { screen = Screen.HOME },
                    onTxClick = { tx -> selectedTx = tx; screen = Screen.TX_DETAIL }
                )
                Screen.TX_DETAIL -> TxDetailScreen(selectedTx, state, Green) { screen = Screen.HISTORY }
                Screen.API_KEYS -> ApiKeysScreen(state, viewModel, Green) { screen = Screen.SETTINGS }
            }
        }
    }
}

// ── Bottom bar ─────────────────────────────────────────────────
@Composable
fun AppBottomBar(current: Screen, state: AppState, Green: Color, onNav: (Screen) -> Unit) {
    NavigationBar(containerColor = CardBg, tonalElevation = 0.dp) {
        listOf(
            Triple(Screen.HOME, Icons.Default.Home, "Home"),
            Triple(Screen.WALLETS, Icons.Default.AccountBalanceWallet, "Wallets"),
            Triple(Screen.GENERATE, Icons.Default.Add, "Generate"),
            Triple(Screen.SETTINGS, Icons.Default.Settings, "Settings")
        ).forEach { (s, icon, label) ->
            NavigationBarItem(
                selected = current == s, onClick = { onNav(s) },
                icon = {
                    BadgedBox(badge = {
                        if (s == Screen.WALLETS && state.wallets.isNotEmpty()) {
                            Badge(containerColor = Green, contentColor = Color.Black) {
                                Text("${state.wallets.filter { it.chainType == state.chainMode }.size}", fontSize = 9.sp)
                            }
                        }
                    }) { Icon(icon, null) }
                },
                label = { Text(label, fontSize = 11.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Green, selectedTextColor = Green,
                    unselectedIconColor = TextSec, unselectedTextColor = TextSec, indicatorColor = BG
                )
            )
        }
    }
}

// ══════════════════════════════════════════════════════════════
// LOCK SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun LockScreen(viewModel: WalletViewModel, state: AppState, Green: Color, showBiometric: ((()->Unit),(()->Unit))->Unit, onUnlocked: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    val biometricEnabled = viewModel.storage.isBiometricEnabled()

    LaunchedEffect(Unit) {
        if (biometricEnabled) {
            showBiometric(
                { viewModel.unlockWithPin(viewModel.storage.getPin() ?: ""); onUnlocked() },
                {}
            )
        }
    }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("💎", fontSize = 56.sp)
        Spacer(Modifier.height(8.dp))
        Text("EVM Wallet", color = TextPri, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Enter PIN to unlock", color = TextSec, fontSize = 14.sp)
        Spacer(Modifier.height(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(6) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pin.length) Green else Border)) }
        }
        state.pinError?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Red, fontSize = 13.sp) }
        Spacer(Modifier.height(32.dp))
        PinPad(Green,
            onDigit = { if (pin.length < 6) pin += it },
            onDelete = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
            onConfirm = { if (pin.length >= 4) { if (viewModel.unlockWithPin(pin)) onUnlocked() else pin = "" } }
        )
        if (biometricEnabled) {
            Spacer(Modifier.height(20.dp))
            TextButton(onClick = { showBiometric({ viewModel.unlockWithPin(viewModel.storage.getPin() ?: ""); onUnlocked() }, {}) }) {
                Icon(Icons.Default.Fingerprint, null, tint = Green, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Use Fingerprint", color = Green)
            }
        }
    }
}

// ── Setup PIN ──────────────────────────────────────────────────
@Composable
fun SetupPinScreen(viewModel: WalletViewModel, Green: Color, onDone: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(1) }
    var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(BG).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("🔐", fontSize = 56.sp)
        Spacer(Modifier.height(16.dp))
        Text("Secure Your Wallet", color = TextPri, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(if (step == 1) "Create a 6-digit PIN" else "Confirm your PIN", color = TextSec, fontSize = 14.sp)
        Spacer(Modifier.height(40.dp))
        val current = if (step == 1) pin else confirmPin
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(6) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < current.length) Green else Border)) }
        }
        if (error.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(error, color = Red, fontSize = 13.sp) }
        Spacer(Modifier.height(32.dp))
        PinPad(Green,
            onDigit = { if (step == 1 && pin.length < 6) pin += it else if (step == 2 && confirmPin.length < 6) confirmPin += it },
            onDelete = { if (step == 1 && pin.isNotEmpty()) pin = pin.dropLast(1) else if (step == 2 && confirmPin.isNotEmpty()) confirmPin = confirmPin.dropLast(1) },
            onConfirm = {
                if (step == 1 && pin.length >= 4) { step = 2; error = "" }
                else if (step == 2 && confirmPin.length >= 4) {
                    if (pin == confirmPin) { viewModel.setupPin(pin); onDone() }
                    else { error = "PINs don't match"; confirmPin = "" }
                }
            }
        )
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = { viewModel.setupPin(""); onDone() }) { Text("Skip for now", color = TextSec, fontSize = 13.sp) }
    }
}

@Composable
fun PinPad(Green: Color, onDigit: (String) -> Unit, onDelete: () -> Unit, onConfirm: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(listOf("1","2","3"), listOf("4","5","6"), listOf("7","8","9"), listOf("","0","⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEach { key ->
                    Box(Modifier.size(72.dp).clip(CircleShape).background(if (key.isEmpty()) Color.Transparent else CardBg2)
                        .clickable(enabled = key.isNotEmpty()) { if (key == "⌫") onDelete() else onDigit(key) },
                        contentAlignment = Alignment.Center) {
                        if (key.isNotEmpty()) Text(key, color = TextPri, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth(0.7f).height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black),
            shape = RoundedCornerShape(14.dp)) { Text("Confirm", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
    }
}

// ══════════════════════════════════════════════════════════════
// HOME SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun HomeScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onSend: () -> Unit, onReceive: () -> Unit, onWalletSwitch: () -> Unit, onSettings: () -> Unit, onHistory: () -> Unit) {
    val wallet = state.activeWallet
    var dragX by remember { mutableFloatStateOf(0f) }
    val bg = if (state.isOledMode) BG_OLED else BG

    Column(Modifier.fillMaxSize().background(bg).verticalScroll(rememberScrollState())) {
        // Top bar with chain toggle
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            // Chain mode toggle
            Row(Modifier.clip(RoundedCornerShape(20.dp)).background(CardBg2)) {
                listOf(ChainType.EVM to "EVM", ChainType.SOLANA to "SOL").forEach { (mode, label) ->
                    val isSelected = state.chainMode == mode
                    Box(Modifier.clip(RoundedCornerShape(20.dp))
                        .background(if (isSelected) (if (mode == ChainType.SOLANA) SolPurple else Green) else Color.Transparent)
                        .clickable { viewModel.setChainMode(mode) }
                        .padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(label, color = if (isSelected) Color.Black else TextSec, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row {
                // Portfolio total
                if (state.portfolioTotalUsd > 0) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(CardBg2).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text("$${String.format("%.2f", state.portfolioTotalUsd)}", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                IconButton(onClick = onHistory) { Icon(Icons.Default.History, null, tint = TextSec) }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, null, tint = TextSec) }
            }
        }

        if (wallet == null || wallet.chainType != state.chainMode) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (state.chainMode == ChainType.SOLANA) "◎" else "💎", fontSize = 64.sp)
                    Spacer(Modifier.height(16.dp))
                    Text("No ${if (state.chainMode == ChainType.SOLANA) "Solana" else "EVM"} Wallets", color = TextPri, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Generate or import a wallet to start", color = TextSec, fontSize = 14.sp)
                }
            }
        } else {
            val walletColor = WalletColors.getColor(wallet.colorTag)

            // Price chart mini
            if (state.priceChart.isNotEmpty()) {
                PriceChartCard(state, Green)
            }

            // Wallet card
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                .pointerInput(state.wallets) {
                    detectHorizontalDragGestures(onDragEnd = {
                        if (abs(dragX) > 80f) {
                            val filtered = state.wallets.filter { it.chainType == state.chainMode }
                            val idx = filtered.indexOf(wallet)
                            val newIdx = if (dragX < 0) (idx + 1).coerceAtMost(filtered.size - 1) else (idx - 1).coerceAtLeast(0)
                            if (newIdx != idx) viewModel.setActiveWallet(filtered[newIdx])
                        }
                        dragX = 0f
                    }) { _, d -> dragX += d }
                }
            ) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF0D2137), Color(0xFF0A1628))))
                    .border(1.dp, walletColor.copy(0.3f), RoundedCornerShape(24.dp)).padding(24.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(walletColor.copy(0.15f)), contentAlignment = Alignment.Center) {
                                Text(wallet.name.first().toString(), color = walletColor, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(wallet.name, color = TextPri, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    if (wallet.isFavorite) Text("⭐", fontSize = 12.sp)
                                }
                                if (wallet.isImported) Text("Imported", color = Blue, fontSize = 11.sp)
                            }
                            TextButton(onClick = onWalletSwitch) {
                                Text("Switch", color = walletColor, fontSize = 13.sp)
                                Icon(Icons.Default.KeyboardArrowDown, null, tint = walletColor, modifier = Modifier.size(16.dp))
                            }
                        }

                        Spacer(Modifier.height(20.dp))
                        val symbol = if (wallet.chainType == ChainType.SOLANA) "SOL" else state.selectedNetwork.symbol
                        Text("Balance", color = TextSec, fontSize = 13.sp)
                        Text("${state.activeWalletBalance} $symbol", color = TextPri, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        if (state.activeWalletBalanceUsd.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(state.activeWalletBalanceUsd, color = TextSec, fontSize = 14.sp)
                                if (state.priceChange24h != 0.0) {
                                    val isUp = state.priceChange24h > 0
                                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(if (isUp) Color(0xFF00E676).copy(0.15f) else Red.copy(0.15f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                        Text("${if (isUp) "▲" else "▼"} ${String.format("%.2f", abs(state.priceChange24h))}%",
                                            color = if (isUp) Color(0xFF00E676) else Red, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        val context = LocalContext.current
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = {}, onLongClick = { copyToClipboard(context, wallet.address, "Address copied!") }).padding(4.dp)) {
                            Text(wallet.shortAddress, color = TextSec, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        }

                        if (state.wallets.filter { it.chainType == state.chainMode }.size > 1) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.wallets.filter { it.chainType == state.chainMode }.take(8).forEach { w ->
                                    Box(Modifier.size(if (w.id == wallet.id) 8.dp else 5.dp).clip(CircleShape)
                                        .background(if (w.id == wallet.id) walletColor else TextSec.copy(0.3f)))
                                }
                            }
                            Text("← Swipe to switch →", color = TextSec.copy(0.5f), fontSize = 10.sp)
                        }

                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = onSend, modifier = Modifier.weight(1f).height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = walletColor, contentColor = Color.Black),
                                shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Default.ArrowUpward, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp)); Text("Send", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = onReceive, modifier = Modifier.weight(1f).height(48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = walletColor),
                                border = BorderStroke(1.dp, walletColor.copy(0.5f)), shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Default.ArrowDownward, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp)); Text("Receive", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Tokens section
            if (state.tokens.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tokens (${state.tokens.size})", color = TextSec, fontSize = 13.sp)
                    TextButton(onClick = { viewModel.loadTokens() }) { Text("Refresh", color = Green, fontSize = 12.sp) }
                }
                state.tokens.take(5).forEach { token -> TokenItem(token) }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

// ── Price chart card ───────────────────────────────────────────
@Composable
fun PriceChartCard(state: AppState, Green: Color) {
    val prices = state.priceChart
    if (prices.isEmpty()) return
    val minPrice = prices.minOf { it.price }
    val maxPrice = prices.maxOf { it.price }
    val range = maxPrice - minPrice
    val isUp = prices.last().price >= prices.first().price
    val lineColor = if (isUp) Green else Red

    Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(100.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Border)) {
        Box(Modifier.fillMaxSize().padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column {
                    Text("$${String.format("%.2f", state.tokenPrice)}", color = TextPri, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(state.selectedNetwork.symbol + " / USD • 24h", color = TextSec, fontSize = 11.sp)
                }
                val change = state.priceChange24h
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(lineColor.copy(0.15f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text("${if (change >= 0) "▲" else "▼"} ${String.format("%.2f", abs(change))}%", color = lineColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            // Simple line chart using Canvas
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(top = 32.dp)) {
                if (prices.size < 2 || range == 0.0) return@Canvas
                val w = size.width; val h = size.height
                val path = androidx.compose.ui.graphics.Path()
                prices.forEachIndexed { i, point ->
                    val x = (i.toFloat() / (prices.size - 1)) * w
                    val y = h - ((point.price - minPrice) / range * h).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, lineColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
            }
        }
    }
}

@Composable
fun TokenItem(token: Token) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
        .clip(RoundedCornerShape(12.dp)).background(CardBg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Blue.copy(0.15f)), contentAlignment = Alignment.Center) {
            Text(token.symbol.take(2), color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(token.name, color = TextPri, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(token.symbol, color = TextSec, fontSize = 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(token.balanceFormatted, color = TextPri, fontSize = 13.sp)
            if (token.valueUsd.isNotBlank()) Text(token.valueUsd, color = TextSec, fontSize = 11.sp)
        }
    }
}

// ══════════════════════════════════════════════════════════════
// WALLETS SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun WalletsScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit, onWalletClick: (Wallet) -> Unit, onGenerate: () -> Unit) {
    var searchText by remember { mutableStateOf("") }
    val bg = if (state.isOledMode) BG_OLED else BG

    Column(Modifier.fillMaxSize().background(bg)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            // Chain indicator
            val modeColor = if (state.chainMode == ChainType.SOLANA) SolPurple else Green
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(modeColor))
                Text("${if (state.chainMode == ChainType.SOLANA) "Solana" else "EVM"} Wallets (${state.wallets.count { it.chainType == state.chainMode }})",
                    color = TextPri, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onGenerate) { Icon(Icons.Default.Add, null, tint = Green) }
        }

        OutlinedTextField(value = searchText, onValueChange = { searchText = it; viewModel.setSearchQuery(it) },
            placeholder = { Text("Search name or address...", color = TextSec, fontSize = 13.sp) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Green, unfocusedBorderColor = Border, cursorColor = Green),
            shape = RoundedCornerShape(12.dp), singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null, tint = TextSec) },
            trailingIcon = { if (searchText.isNotBlank()) IconButton(onClick = { searchText = ""; viewModel.setSearchQuery("") }) { Icon(Icons.Default.Clear, null, tint = TextSec) } })

        Spacer(Modifier.height(8.dp))

        val wallets = viewModel.filteredWallets
        if (wallets.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (state.chainMode == ChainType.SOLANA) "◎" else "💎", fontSize = 48.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(if (searchText.isBlank()) "No wallets yet" else "No results", color = TextSec)
                    if (searchText.isBlank()) { Spacer(Modifier.height(16.dp)); Button(onClick = onGenerate, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black), shape = RoundedCornerShape(14.dp)) { Text("Generate") } }
                }
            }
        } else {
            // Group wallets by favorite first
            val favorites = wallets.filter { it.isFavorite }
            val regular = wallets.filter { !it.isFavorite }

            LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (favorites.isNotEmpty()) {
                    item { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Text("⭐", fontSize = 12.sp); Text("Favorites", color = TextSec, fontSize = 12.sp) } }
                    items(favorites, key = { it.id }) { wallet ->
                        WalletListItem(wallet, wallet.id == state.activeWallet?.id,
                            if (wallet.id == state.activeWallet?.id) "${state.activeWalletBalance} ${if (wallet.chainType == ChainType.SOLANA) "SOL" else state.selectedNetwork.symbol}" else "",
                            Green) { viewModel.setActiveWallet(wallet); onWalletClick(wallet) }
                    }
                    item { Spacer(Modifier.height(8.dp)) }
                }
                if (regular.isNotEmpty()) {
                    if (favorites.isNotEmpty()) item { Text("All Wallets", color = TextSec, fontSize = 12.sp) }
                    items(regular, key = { it.id }) { wallet ->
                        WalletListItem(wallet, wallet.id == state.activeWallet?.id,
                            if (wallet.id == state.activeWallet?.id) "${state.activeWalletBalance} ${if (wallet.chainType == ChainType.SOLANA) "SOL" else state.selectedNetwork.symbol}" else "",
                            Green) { viewModel.setActiveWallet(wallet); onWalletClick(wallet) }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun WalletListItem(wallet: Wallet, isActive: Boolean, balance: String, Green: Color, onClick: () -> Unit) {
    val walletColor = WalletColors.getColor(wallet.colorTag)
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (isActive) CardBg2 else CardBg),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (isActive) walletColor.copy(0.5f) else Border)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(walletColor.copy(0.15f)), contentAlignment = Alignment.Center) {
                Text(wallet.name.first().toString(), color = walletColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(wallet.name, color = TextPri, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    if (wallet.isFavorite) Text("⭐", fontSize = 10.sp)
                    if (wallet.isImported) Badge(containerColor = Blue.copy(0.2f)) { Text("Imported", color = Blue, fontSize = 9.sp) }
                    if (isActive) Badge(containerColor = walletColor.copy(0.2f)) { Text("Active", color = walletColor, fontSize = 9.sp) }
                }
                Text(wallet.shortAddress, color = TextSec, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                Text(timeAgo(wallet.createdAt), color = TextSec.copy(0.6f), fontSize = 10.sp)
            }
            if (balance.isNotBlank()) Text(balance, color = TextPri, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// ══════════════════════════════════════════════════════════════
// WALLET DETAIL
// ══════════════════════════════════════════════════════════════
@Composable
fun WalletDetailScreen(wallet: Wallet, state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit, onSend: (Wallet) -> Unit, onReceive: () -> Unit) {
    val context = LocalContext.current
    var showPrivateKey by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(wallet.name) }
    val walletColor = WalletColors.getColor(wallet.colorTag)
    val symbol = if (wallet.chainType == ChainType.SOLANA) "SOL" else state.selectedNetwork.symbol

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text(wallet.name, color = TextPri, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { viewModel.toggleFavorite(wallet.id) }) {
                Text(if (wallet.isFavorite) "⭐" else "☆", fontSize = 20.sp)
            }
            IconButton(onClick = { showColorPicker = true }) { Icon(Icons.Default.Palette, null, tint = walletColor) }
            IconButton(onClick = { showRenameDialog = true }) { Icon(Icons.Default.Edit, null, tint = TextSec) }
            IconButton(onClick = { showDeleteDialog = true }) { Icon(Icons.Default.Delete, null, tint = Red) }
        }

        Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp), colors = CardDefaults.cardColors(containerColor = CardBg2),
            shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, walletColor.copy(0.3f))) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(walletColor.copy(0.15f)), contentAlignment = Alignment.Center) {
                    Text(wallet.name.first().toString(), color = walletColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
                if (wallet.id == state.activeWallet?.id) {
                    Text("${state.activeWalletBalance} $symbol", color = TextPri, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    if (state.activeWalletBalanceUsd.isNotBlank()) Text(state.activeWalletBalanceUsd, color = TextSec, fontSize = 14.sp)
                } else {
                    Text("Tap to set active & view balance", color = TextSec, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { viewModel.setActiveWallet(wallet) }, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black), shape = RoundedCornerShape(10.dp)) { Text("Set Active") }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(wallet.shortAddress, color = TextSec, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    IconButton(onClick = { copyToClipboard(context, wallet.address, "Address copied!") }, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Default.ContentCopy, null, tint = TextSec, modifier = Modifier.size(14.dp))
                    }
                }
                Text(if (wallet.chainType == ChainType.SOLANA) "Solana" else "EVM", color = if (wallet.chainType == ChainType.SOLANA) SolPurple else Green, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { viewModel.setActiveWallet(wallet); onSend(wallet) }, modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = walletColor, contentColor = Color.Black), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.ArrowUpward, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Send", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { viewModel.setActiveWallet(wallet); onReceive() }, modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = walletColor), border = BorderStroke(1.dp, walletColor.copy(0.5f)), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.ArrowDownward, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Receive", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))
        InfoSection("Wallet Info") {
            InfoRow("Address", wallet.address, true, context)
            InfoRow("Type", if (wallet.chainType == ChainType.SOLANA) "Solana (ed25519)" else "EVM (secp256k1)", false, context)
            InfoRow("Created", timeAgo(wallet.createdAt), false, context)
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp), colors = CardDefaults.cardColors(containerColor = Red.copy(0.08f)),
            shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Red.copy(0.3f))) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, null, tint = Red, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Private Key", color = Red, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showPrivateKey = !showPrivateKey }, modifier = Modifier.size(32.dp)) {
                        Icon(if (showPrivateKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null, tint = Red, modifier = Modifier.size(18.dp))
                    }
                    if (showPrivateKey) IconButton(onClick = { copyToClipboard(context, wallet.privateKey, "Private key copied!") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ContentCopy, null, tint = Red, modifier = Modifier.size(18.dp))
                    }
                }
                if (showPrivateKey) {
                    Spacer(Modifier.height(8.dp))
                    Text(wallet.privateKey, color = Red.copy(0.8f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Text("⚠️ Never share your private key!", color = Red, fontSize = 11.sp)
                } else { Text("Tap eye to reveal", color = TextSec, fontSize = 12.sp) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showColorPicker) {
        AlertDialog(onDismissRequest = { showColorPicker = false }, containerColor = CardBg,
            title = { Text("Wallet Color", color = TextPri) },
            text = { LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.height(120.dp)) {
                items(WalletColors.options) { (tag, color) ->
                    Box(Modifier.padding(6.dp).size(48.dp).clip(CircleShape).background(color)
                        .clickable { viewModel.setWalletColor(wallet.id, tag); showColorPicker = false }
                        .then(if (wallet.colorTag == tag) Modifier.border(3.dp, Color.White, CircleShape) else Modifier))
                }
            }},
            confirmButton = {}, dismissButton = { TextButton(onClick = { showColorPicker = false }) { Text("Cancel", color = TextSec) } })
    }
    if (showRenameDialog) {
        AlertDialog(onDismissRequest = { showRenameDialog = false }, containerColor = CardBg,
            title = { Text("Rename Wallet", color = TextPri) },
            text = { DarkField(newName, { newName = it }, "Name", Green = Green) },
            confirmButton = { TextButton(onClick = { viewModel.renameWallet(wallet.id, newName); showRenameDialog = false }) { Text("Save", color = Green) } },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = TextSec) } })
    }
    if (showDeleteDialog) {
        AlertDialog(onDismissRequest = { showDeleteDialog = false }, containerColor = CardBg,
            title = { Text("Delete Wallet", color = Red) },
            text = { Text("Save your private key first! Cannot be undone.", color = TextSec) },
            confirmButton = { TextButton(onClick = { viewModel.deleteWallet(wallet.id); showDeleteDialog = false; onBack() }) { Text("Delete", color = Red) } },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel", color = TextSec) } })
    }
}

// ══════════════════════════════════════════════════════════════
// SEND SCREEN (with QR scanner)
// ══════════════════════════════════════════════════════════════
@Composable
fun SendScreen(state: AppState, viewModel: WalletViewModel, Green: Color, fromWallet: Wallet?, onBack: () -> Unit) {
    var toAddress by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf("") }
    var resultSuccess by remember { mutableStateOf(false) }
    var showResult by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val symbol = if (fromWallet?.chainType == ChainType.SOLANA) "SOL" else state.selectedNetwork.symbol

    LaunchedEffect(toAddress, amount) {
        if (fromWallet?.chainType == ChainType.EVM && toAddress.length == 42 && amount.isNotBlank()) {
            viewModel.estimateGasAndPrice(fromWallet.address, toAddress, amount)
        }
    }

    if (showQrScanner) {
        QRScannerDialog(onResult = { result ->
            // Extract address from result (handle ethereum: prefix)
            toAddress = result.removePrefix("ethereum:").removePrefix("solana:").split("?").first()
            showQrScanner = false
        }, onDismiss = { showQrScanner = false })
    }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Send $symbol", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))

        if (fromWallet != null) {
            val walletColor = WalletColors.getColor(fromWallet.colorTag)
            Card(colors = CardDefaults.cardColors(containerColor = CardBg2), shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, walletColor.copy(0.3f)), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(walletColor.copy(0.15f)), contentAlignment = Alignment.Center) {
                        Text(fromWallet.name.first().toString(), color = walletColor, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("From", color = TextSec, fontSize = 11.sp)
                        Text(fromWallet.name, color = TextPri, fontSize = 14.sp)
                        Text(fromWallet.shortAddress, color = TextSec, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    Text("${state.activeWalletBalance} $symbol", color = walletColor, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // To address with QR scan button
        OutlinedTextField(value = toAddress, onValueChange = { toAddress = it },
            label = { Text("Recipient Address", color = TextSec) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Green, unfocusedBorderColor = Border, cursorColor = Green),
            shape = RoundedCornerShape(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace),
            trailingIcon = {
                Row {
                    IconButton(onClick = { showQrScanner = true }) { Icon(Icons.Default.QrCodeScanner, null, tint = Green) }
                    IconButton(onClick = {
                        val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                        clip?.getItemAt(0)?.text?.let { toAddress = it.toString() }
                    }) { Icon(Icons.Default.ContentPaste, null, tint = TextSec) }
                }
            })

        Spacer(Modifier.height(12.dp))
        DarkField(amount, { amount = it }, "Amount ($symbol)", keyboard = KeyboardType.Decimal, Green = Green)

        if (fromWallet?.chainType == ChainType.EVM && state.estimatedGas.isNotBlank() && state.estimatedGas != "N/A") {
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = CardBg2), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Gas Price", color = TextSec, fontSize = 13.sp); Text(state.gasPrice, color = TextPri, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Estimated Fee", color = TextSec, fontSize = 13.sp); Text(state.estimatedGas, color = Yellow, fontSize = 13.sp)
                    }
                }
            }
        }

        if (state.addressBook.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Address Book", color = TextSec, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            state.addressBook.forEach { (addr, name) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardBg2).clickable { toAddress = addr }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, null, tint = Blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, color = TextPri, fontSize = 13.sp)
                        Text("${addr.take(8)}...${addr.takeLast(4)}", color = TextSec, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(onClick = { showConfirm = true },
            enabled = toAddress.isNotBlank() && amount.isNotBlank() && !state.isSending,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black),
            shape = RoundedCornerShape(16.dp)) {
            if (state.isSending) { CircularProgressIndicator(Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Sending...", fontWeight = FontWeight.Bold) }
            else { Icon(Icons.Default.ArrowUpward, null); Spacer(Modifier.width(8.dp)); Text("Send $symbol", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
    }

    if (showConfirm && fromWallet != null) {
        AlertDialog(onDismissRequest = { showConfirm = false }, containerColor = CardBg,
            title = { Text("Confirm Transaction", color = TextPri, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConfirmRow("Network", state.selectedNetwork.name)
                    ConfirmRow("From", fromWallet.shortAddress)
                    ConfirmRow("To", "${toAddress.take(8)}...${toAddress.takeLast(4)}")
                    ConfirmRow("Amount", "$amount $symbol")
                    if (state.estimatedGas.isNotBlank()) ConfirmRow("Fee", state.estimatedGas)
                    Text("⚠️ Cannot be reversed!", color = Yellow, fontSize = 12.sp)
                }
            },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    viewModel.sendTransaction(fromWallet, toAddress, amount) { success, msg ->
                        resultSuccess = success
                        resultMessage = if (success) "TX: ${msg.take(20)}..." else msg
                        showResult = true
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black)) { Text("Confirm & Send", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Cancel", color = TextSec) } })
    }

    if (showResult) {
        AlertDialog(onDismissRequest = { showResult = false }, containerColor = CardBg,
            title = { Text(if (resultSuccess) "✅ Sent!" else "❌ Failed", color = if (resultSuccess) Green else Red) },
            text = { Text(resultMessage, color = TextSec, fontFamily = if (resultSuccess) FontFamily.Monospace else FontFamily.Default) },
            confirmButton = { TextButton(onClick = { showResult = false; if (resultSuccess) onBack() }) { Text("OK", color = Green) } })
    }
}

// ══════════════════════════════════════════════════════════════
// RECEIVE SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun ReceiveScreen(state: AppState, Green: Color, onBack: () -> Unit) {
    val wallet = state.activeWallet
    val context = LocalContext.current
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(wallet?.address) { wallet?.address?.let { qrBitmap = QRCodeGenerator.generateQRCode(it, 512) } }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Receive", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
        if (wallet == null) { Text("No wallet selected", color = TextSec) }
        else {
            val walletColor = WalletColors.getColor(wallet.colorTag)
            val symbol = if (wallet.chainType == ChainType.SOLANA) "SOL" else state.selectedNetwork.symbol
            Text(wallet.name, color = TextPri, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (wallet.chainType == ChainType.SOLANA) SolPurple else Green))
                Text(state.selectedNetwork.name, color = TextSec, fontSize = 13.sp)
            }
            Spacer(Modifier.height(24.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp), modifier = Modifier.size(220.dp)) {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    qrBitmap?.let { Image(it.asImageBitmap(), null, modifier = Modifier.fillMaxSize()) }
                        ?: CircularProgressIndicator(color = Green, modifier = Modifier.size(40.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
            Card(colors = CardDefaults.cardColors(containerColor = CardBg2), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp).combinedClickable(onClick = {}, onLongClick = { copyToClipboard(context, wallet.address, "Address copied!") }), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(wallet.address, color = TextPri, fontSize = 13.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
                    Text("Long press to copy", color = TextSec, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { copyToClipboard(context, wallet.address, "Address copied!") },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = walletColor, contentColor = Color.Black),
                shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text("Copy Address", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Text("Only send $symbol on ${state.selectedNetwork.name}", color = TextSec, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

// ══════════════════════════════════════════════════════════════
// GENERATE SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun GenerateScreen(viewModel: WalletViewModel, state: AppState, Green: Color, onDone: () -> Unit) {
    var count by remember { mutableStateOf("1") }
    var importKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val isSolana = state.chainMode == ChainType.SOLANA

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Add ${if (isSolana) "Solana" else "EVM"} Wallet", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        if (isSolana) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(SolPurple.copy(0.1f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("◎", fontSize = 16.sp); Spacer(Modifier.width(8.dp))
                Text("Generating Solana (ed25519) wallets", color = SolPurple, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Generate New Wallets", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        DarkField(count, { if (it.all(Char::isDigit)) count = it }, "Number of wallets", keyboard = KeyboardType.Number, Green = Green)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 5, 10, 50, 100).forEach { n ->
                OutlinedButton(onClick = { count = n.toString() }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Green),
                    border = BorderStroke(1.dp, if (count == n.toString()) Green else Border), shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), modifier = Modifier.height(32.dp)) { Text("$n", fontSize = 12.sp) }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (state.isGenerating) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(state.generationText, color = TextSec, fontSize = 13.sp)
                    Text("${(state.generationProgress * 100).toInt()}%", color = Green, fontSize = 13.sp)
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { state.generationProgress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = Green, trackColor = CardBg2)
            }
        } else {
            Button(onClick = { viewModel.generateWallets(count.toIntOrNull() ?: 1) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (isSolana) SolPurple else Green, contentColor = Color.Black),
                shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp))
                Text("Generate ${count.ifBlank { "1" }} ${if (isSolana) "SOL" else "EVM"} Wallet(s)", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(24.dp))
        Text("Import Existing Wallet", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = importKey, onValueChange = { importKey = it },
            label = { Text(if (isSolana) "Private Key (Base58)" else "Private Key (0x...)", color = TextSec) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { IconButton(onClick = { showKey = !showKey }) { Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null, tint = TextSec) } },
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Blue, unfocusedBorderColor = Border, cursorColor = Blue),
            shape = RoundedCornerShape(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace))
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { if (viewModel.importWallet(importKey.trim())) { importKey = ""; onDone() } },
            enabled = importKey.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue),
            border = BorderStroke(1.dp, Blue.copy(0.5f)), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Import Wallet", fontWeight = FontWeight.Bold)
        }
    }
}

// ══════════════════════════════════════════════════════════════
// HISTORY + TX DETAIL
// ══════════════════════════════════════════════════════════════
@Composable
fun HistoryScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit, onTxClick: (Transaction) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Transaction History", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { state.activeWallet?.let { viewModel.loadTransactions(it.id) } }) { Icon(Icons.Default.Refresh, null, tint = Green) }
        }
        if (state.transactions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("📭", fontSize = 48.sp); Spacer(Modifier.height(12.dp)); Text("No transactions yet", color = TextSec) }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.transactions) { tx ->
                    TransactionItem(tx, state.selectedNetwork.symbol, Green,
                        onLongClick = { copyToClipboard(context, tx.hash, "TX hash copied!") },
                        onClick = { onTxClick(tx) })
                }
            }
        }
    }
}

@Composable
fun TransactionItem(tx: Transaction, symbol: String, Green: Color, onLongClick: () -> Unit, onClick: () -> Unit) {
    val statusColor = when (tx.status) { TxStatus.CONFIRMED -> Green; TxStatus.FAILED -> Red; TxStatus.PENDING -> Yellow }
    Card(modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Border)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (tx.isOutgoing) Red.copy(0.15f) else Green.copy(0.15f)), contentAlignment = Alignment.Center) {
                Icon(if (tx.isOutgoing) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, null, tint = if (tx.isOutgoing) Red else Green)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (tx.isOutgoing) "Sent" else "Received", color = TextPri, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("${tx.hash.take(8)}...${tx.hash.takeLast(4)}", color = TextSec, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                Text(timeAgo(tx.timestamp), color = TextSec, fontSize = 11.sp)
                if (tx.networkName.isNotBlank()) Text(tx.networkName, color = Blue, fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${if (tx.isOutgoing) "-" else "+"}${tx.valueEth} $symbol", color = if (tx.isOutgoing) Red else Green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(statusColor.copy(0.15f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(tx.status.name.lowercase().replaceFirstChar { it.uppercase() }, color = statusColor, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun TxDetailScreen(tx: Transaction?, state: AppState, Green: Color, onBack: () -> Unit) {
    if (tx == null) { onBack(); return }
    val context = LocalContext.current
    val statusColor = when (tx.status) { TxStatus.CONFIRMED -> Green; TxStatus.FAILED -> Red; TxStatus.PENDING -> Yellow }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Transaction Detail", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp), colors = CardDefaults.cardColors(containerColor = CardBg2), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, statusColor.copy(0.3f))) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(if (tx.isOutgoing) Red.copy(0.15f) else Green.copy(0.15f)), contentAlignment = Alignment.Center) {
                    Icon(if (tx.isOutgoing) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, null,
                        tint = if (tx.isOutgoing) Red else Green, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("${if (tx.isOutgoing) "-" else "+"}${tx.valueEth} ${state.selectedNetwork.symbol}", color = TextPri, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(statusColor.copy(0.15f)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Text(tx.status.name, color = statusColor, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        InfoSection("Details") {
            InfoRow("Hash", tx.hash, true, context)
            InfoRow("From", tx.from, true, context)
            InfoRow("To", tx.to, true, context)
            InfoRow("Network", tx.networkName, false, context)
            InfoRow("Time", timeAgo(tx.timestamp), false, context)
            if (tx.gasFee.isNotBlank()) InfoRow("Gas Fee", tx.gasFee, false, context)
            if (tx.blockNumber.isNotBlank()) InfoRow("Block", tx.blockNumber, false, context)
        }

        Spacer(Modifier.height(16.dp))
        if (tx.networkName.isNotBlank()) {
            val explorerUrl = state.selectedNetwork.explorerUrl
            if (explorerUrl.isNotBlank()) {
                OutlinedButton(onClick = { copyToClipboard(context, "$explorerUrl/tx/${tx.hash}", "Explorer link copied!") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Green),
                    border = BorderStroke(1.dp, Green.copy(0.5f)), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.OpenInNew, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text("Copy Explorer Link")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ══════════════════════════════════════════════════════════════
// SETTINGS
// ══════════════════════════════════════════════════════════════
@Composable
fun SettingsScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit, onAddressBook: () -> Unit, onNetwork: () -> Unit, onApiKeys: () -> Unit) {
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showAutoLockDialog by remember { mutableStateOf(false) }
    var showDeleteWalletsDialog by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Settings", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))

        SettingsSection("Security") {
            SettingsItem(Icons.Default.Lock, "Change PIN", "Update your security PIN", Green) { showChangePinDialog = true }
            SettingsItem(Icons.Default.Fingerprint, "Biometric", if (viewModel.storage.isBiometricEnabled()) "Enabled ✓" else "Disabled",
                color = if (viewModel.storage.isBiometricEnabled()) Green else TextPri) {
                val enabled = !viewModel.storage.isBiometricEnabled()
                viewModel.storage.setBiometricEnabled(enabled)
                Toast.makeText(context, if (enabled) "Biometric enabled" else "Biometric disabled", Toast.LENGTH_SHORT).show()
            }
            SettingsItem(Icons.Default.Timer, "Auto-lock", "Lock after ${state.autoLockMinutes} min", Green) { showAutoLockDialog = true }
        }

        Spacer(Modifier.height(16.dp))
        SettingsSection("Appearance") {
            SettingsItem(Icons.Default.Palette, "Theme Color", state.themeColor, Green) { showThemePicker = true }
            SettingsItem(Icons.Default.DarkMode, "OLED Mode", if (state.isOledMode) "Pure black (on)" else "Off",
                color = if (state.isOledMode) Green else TextPri) { viewModel.setOledMode(!state.isOledMode) }
        }

        Spacer(Modifier.height(16.dp))
        SettingsSection("Network & APIs") {
            SettingsItem(Icons.Default.Language, "Network", state.selectedNetwork.name, Green) { onNetwork() }
            SettingsItem(Icons.Default.Key, "API Keys", "Etherscan, Helius RPC", Green) { onApiKeys() }
        }

        Spacer(Modifier.height(16.dp))
        SettingsSection("Wallet") {
            SettingsItem(Icons.Default.Contacts, "Address Book", "${state.addressBook.size} saved", Green) { onAddressBook() }
            SettingsItem(Icons.Default.AccountBalanceWallet, "Total Wallets", "${state.wallets.size} wallets (EVM: ${state.wallets.count { it.chainType == ChainType.EVM }}, SOL: ${state.wallets.count { it.chainType == ChainType.SOLANA }})", Green) {}
            SettingsItem(Icons.Default.FileDownload, "Export Wallets", "Save all to file", color = Orange) {
                val path = viewModel.exportWalletsToFile()
                Toast.makeText(context, "Saved: $path", Toast.LENGTH_LONG).show()
            }
            SettingsItem(Icons.Default.DeleteSweep, "Delete Wallets", "Remove last N wallets", color = Red) { showDeleteWalletsDialog = true }
        }

        Spacer(Modifier.height(16.dp))
        SettingsSection("Danger Zone") {
            SettingsItem(Icons.Default.Lock, "Lock App", "Lock immediately", color = Yellow) { viewModel.lock() }
        }

        Spacer(Modifier.height(24.dp))
        Text("EVM Wallet v3.2 — Multi-Chain", color = TextSec, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }

    if (showChangePinDialog) ChangePinDialog(Green, onDismiss = { showChangePinDialog = false },
        onConfirm = { old, new -> viewModel.changePin(old, new).also { if (it) showChangePinDialog = false } })

    if (showAutoLockDialog) {
        AlertDialog(onDismissRequest = { showAutoLockDialog = false }, containerColor = CardBg,
            title = { Text("Auto-lock Timer", color = TextPri, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 5, 10, 30).forEach { mins ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (state.autoLockMinutes == mins) Green.copy(0.15f) else CardBg2)
                            .clickable { viewModel.setAutoLockMinutes(mins); showAutoLockDialog = false }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$mins minute${if (mins > 1) "s" else ""}", color = TextPri, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            if (state.autoLockMinutes == mins) Icon(Icons.Default.CheckCircle, null, tint = Green, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }, confirmButton = {}, dismissButton = { TextButton(onClick = { showAutoLockDialog = false }) { Text("Cancel", color = TextSec) } })
    }

    if (showThemePicker) {
        AlertDialog(onDismissRequest = { showThemePicker = false }, containerColor = CardBg,
            title = { Text("Theme Color", color = TextPri) },
            text = { LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.height(120.dp)) {
                items(AppThemes.options) { (tag, color) ->
                    Box(Modifier.padding(6.dp).size(48.dp).clip(CircleShape).background(color)
                        .clickable { viewModel.setThemeColor(tag); showThemePicker = false }
                        .then(if (state.themeColor == tag) Modifier.border(3.dp, Color.White, CircleShape) else Modifier))
                }
            }}, confirmButton = {}, dismissButton = { TextButton(onClick = { showThemePicker = false }) { Text("Cancel", color = TextSec) } })
    }

    if (showDeleteWalletsDialog) DeleteWalletsDialog(state.wallets.size, Green,
        onDismiss = { showDeleteWalletsDialog = false },
        onConfirm = { count -> viewModel.deleteLastNWallets(count); showDeleteWalletsDialog = false })
}

// ══════════════════════════════════════════════════════════════
// API KEYS SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun ApiKeysScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit) {
    var etherscanKey by remember { mutableStateOf(state.etherscanApiKey) }
    var heliusRpc by remember { mutableStateOf(state.heliusRpcUrl) }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("API Keys", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))

        Text("Helius RPC (Solana)", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = SolPurple.copy(0.08f)), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SolPurple.copy(0.3f)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Paste your Helius RPC URL here for Solana", color = TextSec, fontSize = 12.sp)
                Text("Format: https://mainnet.helius-rpc.com/?api-key=YOUR_KEY", color = SolPurple, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = heliusRpc, onValueChange = { heliusRpc = it },
            label = { Text("Helius RPC URL", color = TextSec) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = SolPurple, unfocusedBorderColor = Border, cursorColor = SolPurple),
            shape = RoundedCornerShape(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace))
        Spacer(Modifier.height(8.dp))
        Button(onClick = { viewModel.saveHeliusRpc(heliusRpc) }, modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SolPurple, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp)) { Text("Save Helius RPC", fontWeight = FontWeight.Bold) }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(24.dp))

        Text("Etherscan API Key (ERC-20 Tokens)", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Blue.copy(0.08f)), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Blue.copy(0.3f)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Required to show ERC-20 token balances", color = TextSec, fontSize = 12.sp)
                Text("Get free key at etherscan.io/apis", color = Blue, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = etherscanKey, onValueChange = { etherscanKey = it },
            label = { Text("Etherscan API Key", color = TextSec) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Blue, unfocusedBorderColor = Border, cursorColor = Blue),
            shape = RoundedCornerShape(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace))
        Spacer(Modifier.height(8.dp))
        Button(onClick = { viewModel.saveEtherscanKey(etherscanKey) }, modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp)) { Text("Save Etherscan Key", fontWeight = FontWeight.Bold) }
    }
}

// ══════════════════════════════════════════════════════════════
// ADDRESS BOOK
// ══════════════════════════════════════════════════════════════
@Composable
fun AddressBookScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newAddress by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Address Book", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null, tint = Green) }
        }
        if (state.addressBook.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("📒", fontSize = 48.sp); Spacer(Modifier.height(12.dp)); Text("No saved addresses", color = TextSec) }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.addressBook.entries.toList()) { (addr, name) ->
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Border), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(38.dp).clip(CircleShape).background(Blue.copy(0.15f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Person, null, tint = Blue, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, color = TextPri, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text("${addr.take(8)}...${addr.takeLast(4)}", color = TextSec, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                            IconButton(onClick = { viewModel.removeAddressBookEntry(addr) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Delete, null, tint = Red, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAdd) {
        AlertDialog(onDismissRequest = { showAdd = false }, containerColor = CardBg, title = { Text("Add Address", color = TextPri) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { DarkField(newName, { newName = it }, "Name", Green = Green); DarkField(newAddress, { newAddress = it }, "Address", mono = true, Green = Green) } },
            confirmButton = { TextButton(onClick = { if (newName.isNotBlank() && newAddress.isNotBlank()) { viewModel.addAddressBookEntry(newName, newAddress); newName = ""; newAddress = ""; showAdd = false } }) { Text("Add", color = Green) } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel", color = TextSec) } })
    }
}

// ══════════════════════════════════════════════════════════════
// NETWORK SCREEN
// ══════════════════════════════════════════════════════════════
@Composable
fun NetworkScreen(state: AppState, viewModel: WalletViewModel, Green: Color, onBack: () -> Unit) {
    var customName by remember { mutableStateOf("") }
    var customRpc by remember { mutableStateOf("") }
    var customChainId by remember { mutableStateOf("") }
    var customSymbol by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(if (state.isOledMode) BG_OLED else BG).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = TextPri) }
            Text("Network", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))

        // EVM Networks
        Text("EVM Networks", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Networks.evmNetworks.forEach { network ->
            val isSelected = state.selectedNetwork.name == network.name
            val netColor = try { Color(android.graphics.Color.parseColor(network.colorHex)) } catch (e: Exception) { Green }
            Card(onClick = { viewModel.setNetwork(network) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = if (isSelected) CardBg2 else CardBg),
                shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, if (isSelected) netColor.copy(0.5f) else Border)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(netColor))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(network.name, color = TextPri, fontWeight = FontWeight.Medium)
                        Text("${network.symbol} · Chain ${network.chainId}", color = TextSec, fontSize = 12.sp)
                    }
                    if (isSelected) Icon(Icons.Default.CheckCircle, null, tint = netColor, modifier = Modifier.size(20.dp))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        // Solana Networks
        Text("Solana Networks", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Networks.solanaNetworks.forEach { network ->
            val isSelected = state.selectedNetwork.name == network.name
            Card(onClick = { viewModel.setNetwork(network) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = if (isSelected) SolPurple.copy(0.15f) else CardBg),
                shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, if (isSelected) SolPurple.copy(0.5f) else Border)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("◎", fontSize = 14.sp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(network.name, color = TextPri, fontWeight = FontWeight.Medium)
                        Text("${network.symbol} · Solana", color = TextSec, fontSize = 12.sp)
                    }
                    if (isSelected) Icon(Icons.Default.CheckCircle, null, tint = SolPurple, modifier = Modifier.size(20.dp))
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(24.dp))
        Text("Add Custom EVM Network", color = TextSec, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        DarkField(customName, { customName = it }, "Network Name", Green = Green)
        Spacer(Modifier.height(8.dp))
        DarkField(customRpc, { customRpc = it }, "RPC URL (https://...)", Green = Green)
        Spacer(Modifier.height(8.dp))
        DarkField(customChainId, { if (it.all(Char::isDigit)) customChainId = it }, "Chain ID", keyboard = KeyboardType.Number, Green = Green)
        Spacer(Modifier.height(8.dp))
        DarkField(customSymbol, { customSymbol = it }, "Symbol (ETH, MATIC...)", Green = Green)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { viewModel.setCustomRpcUrl(customRpc, customChainId.toLongOrNull() ?: 1L, customSymbol, customName) },
            enabled = customRpc.isNotBlank() && customChainId.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White), shape = RoundedCornerShape(14.dp)) {
            Text("Connect Custom Network", fontWeight = FontWeight.Bold)
        }
    }
}

// ══════════════════════════════════════════════════════════════
// DIALOGS
// ══════════════════════════════════════════════════════════════
@Composable
fun ChangePinDialog(Green: Color, onDismiss: () -> Unit, onConfirm: (String, String) -> Boolean) {
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var showOld by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }

    AlertDialog(onDismissRequest = onDismiss, containerColor = CardBg,
        title = { Text("Change PIN", color = TextPri, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = oldPin, onValueChange = { oldPin = it }, label = { Text("Current PIN", color = TextSec) },
                    visualTransformation = if (showOld) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton(onClick = { showOld = !showOld }) { Icon(if (showOld) Icons.Default.VisibilityOff else Icons.Default.Visibility, null, tint = TextSec) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Green, unfocusedBorderColor = Border),
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = newPin, onValueChange = { newPin = it }, label = { Text("New PIN", color = TextSec) },
                    visualTransformation = if (showNew) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton(onClick = { showNew = !showNew }) { Icon(if (showNew) Icons.Default.VisibilityOff else Icons.Default.Visibility, null, tint = TextSec) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Green, unfocusedBorderColor = Border),
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = confirmPin, onValueChange = { confirmPin = it }, label = { Text("Confirm New PIN", color = TextSec) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Green, unfocusedBorderColor = Border),
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (error.isNotBlank()) Text(error, color = Red, fontSize = 13.sp)
            }
        },
        confirmButton = { Button(onClick = { when { oldPin.isBlank() -> error = "Enter current PIN"; newPin.length < 4 -> error = "Min 4 digits"; newPin != confirmPin -> error = "PINs don't match"; else -> if (!onConfirm(oldPin, newPin)) error = "Incorrect PIN" } }, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black)) { Text("Change", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSec) } })
}

@Composable
fun DeleteWalletsDialog(totalWallets: Int, Green: Color, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var count by remember { mutableStateOf("1") }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = CardBg,
        title = { Text("Delete Wallets", color = Red, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("You have $totalWallets wallets. Delete from end:", color = TextSec, fontSize = 13.sp)
                DarkField(count, { if (it.all(Char::isDigit)) count = it }, "Number to delete", keyboard = KeyboardType.Number, Green = Red)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 5, 10, 50).filter { it <= totalWallets }.forEach { n ->
                        OutlinedButton(onClick = { count = n.toString() }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Red),
                            border = BorderStroke(1.dp, Red.copy(0.4f)), shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.height(32.dp)) { Text("$n", fontSize = 12.sp) }
                    }
                    OutlinedButton(onClick = { count = totalWallets.toString() }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Red),
                        border = BorderStroke(1.dp, Red.copy(0.4f)), shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.height(32.dp)) { Text("All", fontSize = 12.sp) }
                }
                if (error.isNotBlank()) Text(error, color = Red, fontSize = 13.sp)
                Text("⚠️ Save private keys first!", color = Yellow, fontSize = 12.sp)
            }
        },
        confirmButton = { Button(onClick = { val n = count.toIntOrNull() ?: 0; when { n <= 0 -> error = "Enter valid number"; n > totalWallets -> error = "Only $totalWallets wallets"; else -> onConfirm(n) } }, colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) { Text("Delete", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSec) } })
}

// ══════════════════════════════════════════════════════════════
// REUSABLE COMPONENTS
// ══════════════════════════════════════════════════════════════
@Composable
fun DarkField(value: String, onValueChange: (String) -> Unit, label: String, mono: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, Green: Color) {
    OutlinedTextField(value = value, onValueChange = onValueChange, label = { Text(label, color = TextSec) },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPri, unfocusedTextColor = TextPri, focusedBorderColor = Green, unfocusedBorderColor = Border, cursorColor = Green),
        shape = RoundedCornerShape(12.dp),
        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default))
}

@Composable
fun InfoSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp), colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = TextSec, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(12.dp)); content()
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, copyable: Boolean, context: Context) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSec, fontSize = 13.sp, modifier = Modifier.width(80.dp))
        Text(value, color = TextPri, fontSize = 13.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (copyable) IconButton(onClick = { copyToClipboard(context, value, "$label copied!") }, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Default.ContentCopy, null, tint = TextSec, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = TextSec, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Border)) { Column { content() } }
}

@Composable
fun SettingsItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, Green: Color, color: Color = TextPri, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = TextSec, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ChevronRight, null, tint = TextSec, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ConfirmRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextSec, fontSize = 13.sp); Text(value, color = TextPri, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

fun copyToClipboard(context: Context, text: String, message: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("wallet", text))
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
