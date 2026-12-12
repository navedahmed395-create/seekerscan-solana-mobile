# SeekerScan — Pocket Solana Token Safety, QR Scanner & Price Alerts

A native Android app (Kotlin + Jetpack Compose) for Solana Mobile / Seeker. Scan a token QR code (or paste a mint), and in a few seconds you get a plain-English safety and liquidity card built from live CoinGecko data, with a LOW / MEDIUM / HIGH risk rating. You can set price and liquidity alerts that arrive as real Android notifications, and sign the verdict with your wallet through Mobile Wallet Adapter.

Built for the **CoinGecko Long Tail: Seeker Mobile Apps with CoinGecko Data** bounty on Superteam Earn.

**Download the APK:** [Releases → v1.0.0 → seekerscan.apk](https://github.com/navedahmed395-create/seekerscan-solana-mobile/releases/latest)

## Screenshots

These were taken on a real Android 13 emulator (Pixel 6, API 33) with live CoinGecko data and Solana Mobile Fake Wallet.

| Scan | Radar | Alerts + notification | Wallet (MWA connect + signed attestation) |
|---|---|---|---|
| <img src="screenshots/scan.png" width="200"> | <img src="screenshots/radar.png" width="200"> | <img src="screenshots/alerts.png" width="200"> | <img src="screenshots/wallet.png" width="200"> |

A demo video is recorded automatically on GitHub Actions: \`.github/workflows/emulator-demo.yml\` boots the emulator, installs SeekerScan and Fake Wallet, and drives the full flow (scan, radar, alert notification, MWA connect and sign).

## Features

| Tab | What it does |
|---|---|
| **Scan** | Camera QR scanner (ZXing) that accepts a raw mint, a `solana:` URI or a GeckoTerminal link. You can also paste a mint or tap a preset (BONK, JUP, WIF, POPCAT). Shows live price, 24h change, pool liquidity, 24h volume, pool age, buys and sells, buy pressure, mint and freeze authority, top-10 holder share, holder count, GT score, honeypot flag and the CoinGecko aggregate price. A **HIGH** risk result triggers a haptic warning (`VibrationEffect`). |
| **Radar** | Live trending Solana pools. Tap any pool to run a full safety scan on it. |
| **Alerts** | Alerts for price above or below a level, and for liquidity dropping under a floor. **WorkManager** checks them every 15 minutes in the background and fires native Android notifications. A **Test alert now** button sends a real notification with the live CoinGecko price. |
| **Wallet** | Connects through **Mobile Wallet Adapter** (Solana Mobile Seeker Connect), shows the public key and live devnet SOL balance (Solana RPC), and signs a **Safety Attestation** message (token, risk verdict, price, timestamp) with `sign_messages`, then displays the signature. |

## How the CoinGecko API is used

Every number on screen comes from a live call. No API key is needed and none is bundled.

| Endpoint | Used for |
|---|---|
| `GET /api/v2/networks/solana/tokens/{mint}/pools` (GeckoTerminal / CoinGecko on-chain) | Picks the pool with the highest 24h volume. Gives price, 24h change, liquidity (`reserve_in_usd`), 24h volume, pool age, 24h buys and sells, and the DEX |
| `GET /api/v2/networks/solana/tokens/{mint}/info` | Mint and freeze authority, top-10 holder %, holder count, GT score, honeypot flag |
| `GET /api/v2/networks/solana/trending_pools` | The Radar tab |
| `GET /api/v3/simple/token_price/solana` (CoinGecko) | Aggregate market price, used to flag a gap between the pool price and the aggregate price |

The risk engine (`RiskEngine.kt`) is pure Kotlin and fully unit-tested. It adds up risk points for honeypot flags, active authorities, thin liquidity, holder concentration, very new pools, low trade counts, heavy sell pressure, a low GT score and a pool-vs-aggregate price gap. The app shows "Data powered by CoinGecko API & GeckoTerminal" on screen.

## How Solana Mobile is used

- Scaffolded from the official Solana Mobile template (`npx solana-mobile create -t kotlin-compose-minimal`).
- `com.solanamobile:seeker-connect` (built on Mobile Wallet Adapter clientlib 2.x) handles `authorize` / connect, reauthorizes from a cached auth token, signs messages and disconnects. The chain is `solana:devnet`.
- The app reads the SOL balance through public Solana JSON-RPC `getBalance`.
- It works with any MWA wallet: Seeker / Saga, Phantom, Solflare, or Solana Mobile's **Fake Wallet** (`fakewallet-v1-debug.apk` from [mobile-wallet-adapter releases](https://github.com/solana-mobile/mobile-wallet-adapter/releases)) on any Android device or emulator.

## Build

Requirements: JDK 21 (the Gradle daemon toolchain), Android SDK with platform 37.

```bash
cp .env.example .env            # optional; no keys needed
./gradlew test                  # unit tests
./gradlew assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
# signed release:
SEEKERSCAN_KEYSTORE=/path/release.jks SEEKERSCAN_KEYSTORE_PASSWORD=... ./gradlew assembleRelease
```

Install with `adb install seekerscan.apk`. Then install Fake Wallet (or any MWA wallet) to try the connect and sign flow.

## Privacy and secrets

- The app and the repo contain no API keys, no backend and no analytics.
- The only network calls go to the public CoinGecko / GeckoTerminal APIs and public Solana RPC.
- Alerts are stored on the device only (SharedPreferences).
- Nothing in this app gives financial advice.

## Tech

Kotlin 2.4 · Jetpack Compose Material 3 · Seeker Connect / Mobile Wallet Adapter · WorkManager · ZXing · org.json · JUnit (16 tests).

## License

MIT
