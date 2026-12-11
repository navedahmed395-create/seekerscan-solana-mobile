package com.seekerscan

import android.app.Application
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.seekerscan.alerts.AlertStore
import com.seekerscan.alerts.AlertWorker
import com.seekerscan.alerts.Notifier
import com.seekerscan.data.GeckoApi
import com.seekerscan.data.PriceAlert
import com.seekerscan.data.RiskEngine
import com.seekerscan.data.RiskLevel
import com.seekerscan.data.RiskReport
import com.seekerscan.data.SolanaRpc
import com.seekerscan.data.TokenIntel
import com.seekerscan.data.TrendingPool
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

data class WalletUiState(
    val address: String? = null,
    val isLoading: Boolean = false,
    val message: String? = null,
    val solBalance: Double? = null,
    val signature: String? = null,
    val attestation: String? = null,
)

data class ScanUiState(
    val input: String = "",
    val loading: Boolean = false,
    val intel: TokenIntel? = null,
    val risk: RiskReport? = null,
    val error: String? = null,
)

data class TrendingUiState(val loading: Boolean = false, val pools: List<TrendingPool> = emptyList(), val error: String? = null)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("SeekerScan", "https://github.com/navedahmed395-create/seekerscan-solana-mobile", "favicon.ico"),
            chain = "solana:devnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    private val _scan = MutableStateFlow(ScanUiState())
    val scan: StateFlow<ScanUiState> = _scan.asStateFlow()

    private val _trending = MutableStateFlow(TrendingUiState())
    val trending: StateFlow<TrendingUiState> = _trending.asStateFlow()

    private val _alerts = MutableStateFlow(AlertStore.load(application))
    val alerts: StateFlow<List<PriceAlert>> = _alerts.asStateFlow()

    private val _alertMsg = MutableStateFlow<String?>(null)
    val alertMsg: StateFlow<String?> = _alertMsg.asStateFlow()

    init {
        seekerConnect.authorization
            .onEach { authorization ->
                val addr = authorization?.accounts?.firstOrNull()?.address
                _uiState.update { it.copy(address = addr) }
                if (addr != null) refreshBalance()
            }
            .launchIn(viewModelScope)
        viewModelScope.launch { runCatching { seekerConnect.restore() } }
        AlertWorker.schedule(application)
    }

    // ---------- Scanner ----------
    fun setInput(v: String) = _scan.update { it.copy(input = v) }

    fun scanToken(raw: String) {
        val mint = RiskEngine.extractMint(raw)
        if (mint == null) { _scan.update { it.copy(error = "That doesn't look like a Solana mint address") }; return }
        _scan.update { it.copy(input = mint, loading = true, error = null) }
        viewModelScope.launch {
            try {
                val intel = GeckoApi.tokenIntel(mint)
                val risk = RiskEngine.assess(intel)
                _scan.update { it.copy(loading = false, intel = intel, risk = risk) }
                if (risk.level == RiskLevel.HIGH) vibrateWarning()
            } catch (e: Exception) {
                _scan.update { it.copy(loading = false, error = e.message ?: "Lookup failed") }
            }
        }
    }

    private fun vibrateWarning() {
        val ctx = getApplication<Application>()
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31)
            ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120, 80, 300), -1))
    }

    // ---------- Trending ----------
    fun loadTrending() {
        _trending.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try { _trending.update { it.copy(loading = false, pools = GeckoApi.trending()) } }
            catch (e: Exception) { _trending.update { it.copy(loading = false, error = e.message) } }
        }
    }

    // ---------- Alerts ----------
    fun addAlert(mint: String, symbol: String, above: Double?, below: Double?, minLiq: Double?) {
        val list = _alerts.value.filterNot { it.mint == mint } + PriceAlert(mint, symbol, above, below, minLiq)
        _alerts.value = list
        AlertStore.save(getApplication(), list)
        _alertMsg.value = "Alert saved for $symbol. Checked every 15 minutes in the background."
    }

    fun removeAlert(mint: String) {
        val list = _alerts.value.filterNot { it.mint == mint }
        _alerts.value = list
        AlertStore.save(getApplication(), list)
    }

    fun testAlertNow() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val target = _alerts.value.firstOrNull()
            val mint = target?.mint ?: _scan.value.intel?.mint ?: "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
            val sym = target?.symbol ?: _scan.value.intel?.symbol ?: "BONK"
            try {
                val (price, liq) = GeckoApi.priceAndLiquidity(mint)
                val text = "$sym live price ${RiskEngine.fmtUsd(price)} · liquidity ${RiskEngine.fmtCompact(liq)}"
                val ok = Notifier.show(ctx, 999, "SeekerScan test alert", text)
                _alertMsg.value = if (ok) "Notification sent: $text" else "Allow notifications to receive alerts"
            } catch (e: Exception) { _alertMsg.value = "Test failed: ${e.message}" }
        }
    }

    // ---------- Wallet (Mobile Wallet Adapter via Seeker Connect) ----------
    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform { seekerConnect.connect(host); "Wallet connected" }
    }

    fun refreshBalance() {
        val addr = _uiState.value.address ?: return
        viewModelScope.launch {
            runCatching { SolanaRpc.balanceSol(addr) }
                .onSuccess { b -> _uiState.update { it.copy(solBalance = b) } }
        }
    }

    /** Signs an off-chain "Safety Attestation" for the last scanned token with the connected wallet. */
    fun signAttestation(host: ComponentActivity) = host.lifecycleScope.launch {
        perform {
            val address = checkNotNull(_uiState.value.address)
            val intel = _scan.value.intel
            val risk = _scan.value.risk
            val msg = buildString {
                append("SeekerScan Safety Attestation\n")
                append("Wallet: ").append(address).append('\n')
                if (intel != null && risk != null) {
                    append("Token: ").append(intel.symbol).append(" (").append(intel.mint).append(")\n")
                    append("Risk: ").append(risk.level.name).append(" (").append(risk.score).append("/100)\n")
                    append("Price: ").append(RiskEngine.fmtUsd(intel.priceUsd)).append('\n')
                } else append("Watchlist check-in\n")
                append("Source: CoinGecko API / GeckoTerminal\n")
                append("Time: ").append(Instant.now().toString())
            }
            val signature = seekerConnect.signMessages(host, listOf(address), listOf(msg.encodeToByteArray())).single()
            val sig58 = Base58.encodeToString(signature.takeLast(64).toByteArray())
            _uiState.update { it.copy(signature = sig58, attestation = msg) }
            "Attestation signed by wallet"
        }
    }

    fun disconnect() = viewModelScope.launch {
        perform { seekerConnect.disconnect(); _uiState.update { it.copy(solBalance = null, signature = null, attestation = null) }; null }
    }

    private suspend fun perform(action: suspend () -> String?) {
        _uiState.update { it.copy(isLoading = true, message = null) }
        try {
            val message = action()
            _uiState.update { it.copy(message = message) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "Failed: ${e.code}") }
        } catch (e: Exception) {
            _uiState.update { it.copy(message = "Failed: ${e.message}") }
        } finally {
            _uiState.update { it.copy(isLoading = false) }
        }
    }
}
