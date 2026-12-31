# Paper Trader

A practice trading app for BTC/USD on iPhone and iPad. It uses live prices from Binance and practice money. No real order is ever sent.

The app is being built one feature at a time. The specs are in `openspec/`, and the rules for working on it are in `CLAUDE.md`.

## Build and run

You need a Mac with an Apple chip, Xcode 27.3 with an iOS simulator, and JDK 17.

1. Check Java with `java -version`. It must say 17. If you use Homebrew, `brew install openjdk@17` installs it. Then follow the message it prints, so that your Mac can find it.
2. Open `iosApp/PaperTrader.xcodeproj` in Xcode.
3. Choose the scheme `PaperTrader` and an iPhone simulator, then press Run.

The first build downloads the Kotlin tools and takes several minutes. Later builds are much faster.

## Run it on your own iPhone

Create the file `iosApp/Config/Local.xcconfig`. Git ignores it.

```
DEVELOPMENT_TEAM = <your Apple team ID>
APP_BUNDLE_ID = <an ID of your own, such as com.example.papertrader>
```

## The three builds

| Build | Name on the phone | For |
|---|---|---|
| Debug | Paper Trader D | Daily work |
| Profile | Paper Trader P | Measuring speed. It is Release plus the debug tools |
| Release | Paper Trader | Users |

They install side by side and never share data.

## Checks

| Command | Does |
|---|---|
| `tools/format.sh` | Formats Kotlin and Swift |
| `tools/fast.sh` | Lint, project rules and logic tests. Run it before every commit |
| `tools/full.sh` | All of that, and the tests on a simulator |
| `tools/full.sh --all-builds` | All of that, and the Profile and Release builds |
