package com.seekerscan

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.seekerscan.data.RiskEngine
import com.seekerscan.data.RiskLevel
import com.seekerscan.ui.theme.SeekerscanTheme
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

val Accent = Color(0xFF14F195)
val Card = Color(0xFF141A22)
val Muted = Color(0xFF8A94A6)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SeekerscanTheme {
                val vm: MainViewModel = viewModel()
                val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                    vm.loadTrending()
                }
                var tab by remember { mutableIntStateOf(0) }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color(0xFF0B0F14),
                    bottomBar = {
                        NavigationBar(containerColor = Card) {
                            listOf("⌖" to "Scan", "📡" to "Radar", "🔔" to "Alerts", "◎" to "Wallet").forEachIndexed { i, (ic, label) ->
                                NavigationBarItem(
                                    selected = tab == i, onClick = { tab = i },
                                    icon = { Text(ic, fontSize = 20.sp) }, label = { Text(label) },
                                )
                            }
                        }
                    },
                ) { pad ->
                    Column(Modifier.padding(pad).fillMaxSize()) {
                        Header()
                        when (tab) {
                            0 -> ScanScreen(vm, onAlert = { tab = 2 })
                            1 -> RadarScreen(vm, onPick = { vm.scanToken(it); tab = 0 })
                            2 -> AlertsScreen(vm)
                            else -> WalletScreen(vm, this@MainActivity)
                        }
                    }
                }
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }
}

@Composable
fun Header() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("SeekerScan", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Accent)
        Text("Pocket Solana token safety · Data powered by CoinGecko API & GeckoTerminal", fontSize = 11.sp, color = Muted)
    }
}

@Composable
fun SCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).background(Card, RoundedCornerShape(16.dp)).padding(14.dp),
        content = content,
    )
}

@Composable
fun Row2(k: String, v: String, color: Color = Color.White) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Muted, fontSize = 14.sp); Text(v, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

val PRESETS = listOf(
    "BONK" to "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
    "JUP" to "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
    "WIF" to "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
    "POPCAT" to "7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr",
)

@Composable
fun ScanScreen(vm: MainViewModel, onAlert: () -> Unit) {
    val s by vm.scan.collectAsStateWithLifecycle()
    val scanner = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { vm.scanToken(it) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Button(
            onClick = {
                scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("Point at a Solana token QR code").setBeepEnabled(false).setOrientationLocked(false))
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) { Text("📷  Scan token QR code", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = s.input, onValueChange = vm::setInput, singleLine = true,
            label = { Text("…or paste a Solana mint address") }, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PRESETS.forEach { (sym, mint) ->
                AssistChip(onClick = { vm.scanToken(mint) }, label = { Text(sym, fontSize = 12.sp) })
            }
        }
        Button(onClick = { vm.scanToken(s.input) }, enabled = !s.loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (s.loading) "Checking live CoinGecko data…" else "Check token")
        }
        s.error?.let { Text(it, color = Color(0xFFFF6B6B), modifier = Modifier.padding(top = 8.dp)) }
        val t = s.intel; val r = s.risk
        if (t != null && r != null) {
            val rc = when (r.level) { RiskLevel.LOW -> Accent; RiskLevel.MEDIUM -> Color(0xFFFFC857); RiskLevel.HIGH -> Color(0xFFFF4D4D) }
            SCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${t.name} (${t.symbol})", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
                        Text(RiskEngine.fmtUsd(t.priceUsd), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        val ch = t.change24hPct
                        Text(if (ch == null) "24h —" else "24h %+.2f%%".format(ch), color = if ((ch ?: 0.0) >= 0) Accent else Color(0xFFFF6B6B))
                    }
                    Column(
                        Modifier.background(rc.copy(alpha = 0.18f), RoundedCornerShape(12.dp)).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(r.level.name, color = rc, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        Text("risk ${r.score}/100", color = rc, fontSize = 11.sp)
                    }
                }
            }
            SCard {
                Text("Why", fontWeight = FontWeight.Bold, color = Color.White)
                r.reasons.forEach { Text("• $it", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 3.dp)) }
            }
            SCard {
                Text("Market & liquidity", fontWeight = FontWeight.Bold, color = Color.White)
                Row2("Pool liquidity", RiskEngine.fmtCompact(t.liquidityUsd))
                Row2("24h volume", RiskEngine.fmtCompact(t.volume24hUsd))
                Row2("Pool age", t.poolAgeHours?.let { if (it < 48) "%.0f h".format(it) else "%.0f days".format(it / 24) } ?: "—")
                Row2("24h buys / sells", "${t.buys24h} / ${t.sells24h}")
                Row2("Buy pressure", RiskEngine.buyPressurePct(t)?.let { "%.0f%%".format(it) } ?: "—")
                Row2("Top pool", "${t.poolName ?: "—"} · ${t.dex ?: ""}")
                Row2("CoinGecko aggregate", RiskEngine.fmtUsd(t.aggregatePriceUsd))
            }
            SCard {
                Text("Token safety", fontWeight = FontWeight.Bold, color = Color.White)
                fun yn(b: Boolean?) = when (b) { true -> "ACTIVE ⚠"; false -> "Revoked ✓"; null -> "Unknown" }
                Row2("Mint authority", yn(t.mintAuthorityActive), if (t.mintAuthorityActive == true) Color(0xFFFF6B6B) else Color.White)
                Row2("Freeze authority", yn(t.freezeAuthorityActive), if (t.freezeAuthorityActive == true) Color(0xFFFF6B6B) else Color.White)
                Row2("Top 10 holders", t.top10HolderPct?.let { "%.1f%%".format(it) } ?: "—")
                Row2("Holders", t.holderCount?.let { "%,d".format(it) } ?: "—")
                Row2("GT score", t.gtScore?.let { "%.0f / 100".format(it) } ?: "—")
                Row2("Honeypot check", t.honeypot ?: "—")
            }
            OutlinedButton(onClick = onAlert, modifier = Modifier.fillMaxWidth()) { Text("🔔  Set a price alert for ${t.symbol}") }
            Text(
                "Data powered by CoinGecko API & GeckoTerminal (tokens/{mint}/pools, tokens/{mint}/info, simple/token_price). Not financial advice.",
                fontSize = 11.sp, color = Muted, modifier = Modifier.padding(vertical = 10.dp),
            )
        }
    }
}

@Composable
fun RadarScreen(vm: MainViewModel, onPick: (String) -> Unit) {
    val s by vm.trending.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Trending Solana pools", fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::loadTrending) { Text(if (s.loading) "Loading…" else "Refresh") }
        }
        s.error?.let { Text(it, color = Color(0xFFFF6B6B)) }
        LazyColumn {
            items(s.pools) { p ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Card, RoundedCornerShape(14.dp))
                        .clickable { onPick(p.baseMint) }.padding(12.dp)
                ) {
                    Row {
                        Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        val ch = p.change24hPct
                        Text(if (ch == null) "—" else "%+.1f%%".format(ch), color = if ((ch ?: 0.0) >= 0) Accent else Color(0xFFFF6B6B))
                    }
                    Text("${RiskEngine.fmtUsd(p.priceUsd)} · liq ${RiskEngine.fmtCompact(p.liquidityUsd)} · vol ${RiskEngine.fmtCompact(p.volume24hUsd)}", color = Muted, fontSize = 12.sp)
                    Text("Tap for safety scan →", color = Accent, fontSize = 11.sp)
                }
            }
            item { Text("Source: GeckoTerminal trending_pools (CoinGecko on-chain API)", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(8.dp)) }
        }
    }
}

@Composable
fun AlertsScreen(vm: MainViewModel) {
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val msg by vm.alertMsg.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    var mint by remember(scan.intel) { mutableStateOf(scan.intel?.mint ?: PRESETS[0].second) }
    var sym by remember(scan.intel) { mutableStateOf(scan.intel?.symbol ?: "BONK") }
    var above by remember { mutableStateOf("") }
    var below by remember { mutableStateOf("") }
    var liq by remember { mutableStateOf("") }
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        SCard {
            Text("New alert", fontWeight = FontWeight.Bold, color = Color.White)
            OutlinedTextField(mint, { mint = it }, label = { Text("Mint address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(sym, { sym = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(above, { above = it }, label = { Text("Above $") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                OutlinedTextField(below, { below = it }, label = { Text("Below $") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(liq, { liq = it }, label = { Text("Alert if liquidity under $") }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                vm.addAlert(mint.trim(), sym.trim(), above.toDoubleOrNull(), below.toDoubleOrNull(), liq.toDoubleOrNull())
            }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Save alert") }
        }
        Button(
            onClick = vm::testAlertNow, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) { Text("Test alert now (live CoinGecko price)", fontWeight = FontWeight.Bold) }
        msg?.let { Text(it, color = Accent, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        Text("Active alerts (background check every 15 min via WorkManager)", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        alerts.forEach { a ->
            SCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.symbol, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(listOfNotNull(
                            a.above?.let { "≥ " + RiskEngine.fmtUsd(it) }, a.below?.let { "≤ " + RiskEngine.fmtUsd(it) },
                            a.minLiquidity?.let { "liq < " + RiskEngine.fmtCompact(it) },
                        ).joinToString(" · ").ifEmpty { "no thresholds" }, color = Muted, fontSize = 12.sp)
                    }
                    TextButton(onClick = { vm.removeAlert(a.mint) }) { Text("Remove") }
                }
            }
        }
    }
}

@Composable
fun WalletScreen(vm: MainViewModel, host: ComponentActivity) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        SCard {
            Text("Mobile Wallet Adapter (Solana devnet)", fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            if (state.address == null) {
                SeekerConnectButton(onClick = { vm.connect(host) }, enabled = !state.isLoading)
            } else {
                Text("Connected", color = Accent)
                Text(state.address!!, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Row2("SOL balance (devnet)", state.solBalance?.let { "%.4f SOL".format(it) } ?: "…")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::refreshBalance) { Text("Refresh") }
                    OutlinedButton(onClick = vm::disconnect, enabled = !state.isLoading) { Text("Disconnect") }
                }
            }
        }
        if (state.address != null) {
            SCard {
                Text("Sign a Safety Attestation", fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    scan.intel?.let { "For ${it.symbol}: risk ${scan.risk?.level} — your wallet signs this verdict via MWA." }
                        ?: "Scan a token first, or sign a watchlist check-in.",
                    color = Muted, fontSize = 13.sp,
                )
                Button(
                    onClick = { vm.signAttestation(host) }, enabled = !state.isLoading, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                ) { Text("✍  Sign with wallet", fontWeight = FontWeight.Bold) }
                state.attestation?.let { Text(it, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)) }
                state.signature?.let {
                    Text("Signature (base58):", color = Accent, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    Text(it, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }
        state.message?.let { Text(it, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(8.dp)) }
    }
}
