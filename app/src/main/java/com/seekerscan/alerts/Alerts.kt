package com.seekerscan.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.seekerscan.MainActivity
import com.seekerscan.R
import com.seekerscan.data.GeckoApi
import com.seekerscan.data.PriceAlert
import com.seekerscan.data.RiskEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AlertStore {
    private const val PREFS = "seekerscan_alerts"
    fun load(ctx: Context): List<PriceAlert> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("alerts", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PriceAlert(
                mint = o.getString("mint"),
                symbol = o.optString("symbol", "?"),
                above = if (o.has("above")) o.getDouble("above") else null,
                below = if (o.has("below")) o.getDouble("below") else null,
                minLiquidity = if (o.has("minLiq")) o.getDouble("minLiq") else null,
            )
        }
    }
    fun save(ctx: Context, alerts: List<PriceAlert>) {
        val arr = JSONArray()
        alerts.forEach { a ->
            val o = JSONObject().put("mint", a.mint).put("symbol", a.symbol)
            a.above?.let { o.put("above", it) }; a.below?.let { o.put("below", it) }
            a.minLiquidity?.let { o.put("minLiq", it) }
            arr.put(o)
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("alerts", arr.toString()).apply()
    }
}

object Notifier {
    const val CHANNEL = "price_alerts"
    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Price & liquidity alerts", NotificationManager.IMPORTANCE_HIGH)
            )
        }
    }
    fun canNotify(ctx: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(ctx: Context, id: Int, title: String, text: String): Boolean {
        ensureChannel(ctx)
        if (!canNotify(ctx)) return false
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text + "\nData: CoinGecko API & GeckoTerminal"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(ctx).notify(id, n)
        return true
    }
}

/** Runs every 15 minutes (Android minimum) and fires a notification when a threshold is crossed. */
class AlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val alerts = AlertStore.load(applicationContext)
        alerts.forEachIndexed { i, a ->
            val (price, liq) = runCatching { GeckoApi.priceAndLiquidity(a.mint) }.getOrElse { return Result.retry() }
            RiskEngine.checkAlert(a, price, liq)?.let { msg ->
                Notifier.show(applicationContext, 1000 + i, "SeekerScan alert: ${a.symbol}", msg)
            }
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("seekerscan-alerts", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
