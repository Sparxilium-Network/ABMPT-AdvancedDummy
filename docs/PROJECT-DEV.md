# Development Guide

> Last modified: 2026-12-13 | Base commit: 1b22f88

English | [繁體中文](PROJECT-DEV.zh-TW.md)

See also: [MCP tools](MCP-TOOLS.md). When adding or changing a tool, update both `MCP-TOOLS.md` (English) and `MCP-TOOLS.zh-TW.md` (Traditional Chinese). Every document has an English version (the plain file name) and a Traditional Chinese version (`.zh-TW.md`); change both together.

## Architecture

```
AI client ──HTTP POST /mcp (JSON-RPC, bindAddress + Bearer token)──► McpHttpServer (Netty)
                                                             │ virtual threads
                                                             ▼
                                                       McpProtocol ──► tools/*
                                                             │ call listener (before each tool)
                                                             ▼
                                                       Activity ──► ActivityHud (top right), chat descriptions, input lock
                                                                         │ ClientThread.call (runs on the client thread)
                                                                         ▼
                                                                  Minecraft client state
NeoForge ClientChatReceivedEvent, TitleCaptureMixin ──► ChatCapture ──► MessageLog (ring buffer, id cursor, waitFor)
Sound / particle packets ──► EffectCaptureMixin ──► EffectLog (up to 1000 entries, separate from messages)
ClientTickEvent.Pre ──► Movement (re-presses the movement keys every tick, walks through the waypoints of a PathFinder route)
```

- **Own MCP implementation** instead of the official Java SDK (which brings about 9.6 MB of Jackson, Reactor and Jetty). Tools only; sessionless Streamable HTTP: one JSON-RPC message per POST answered directly with `application/json`, 202 for notifications, 405 for GET.
- **HTTP on Netty**: Minecraft already ships `netty-codec-http`, while the launcher's bundled Java may lack `jdk.httpserver`.
- **Security**: bound to `bindAddress` (default `127.0.0.1`; an IP literal, never resolved through DNS); `HttpGuard.clientOk` closes connections from sources that are not this computer (loopback, the bind address, own adapter addresses) or in `allowedClients` as soon as they connect, logging each address once; the token is compared in constant time after SHA-256; `Host` must be localhost with this server's port, or, when bound to a non-loopback address, any IP literal with the port (host names are refused, against DNS rebinding); `Origin`, if present, follows the same rule; 1 MB body limit. The token is never logged. A non-loopback bind address logs a warning because the token travels as plain HTTP; the settings screen shows it in red.
- **Threads**: game state may only be touched on the client thread, so tools queue work with `ClientThread.call` and wait (10-second timeout); waiting for messages, `settleMs` and similar run on MCP's virtual threads without blocking the game.
- **Window brand**: `WindowBrandMixin` replaces the icon set in `Window.setIcon(PackMetadataResources, IconSet)` with ours through the private `setIcon(List)` (`WindowAccessor`) and remembers the vanilla source. `window.properties` has separate `icon` and `title` conditions (`ALWAYS`, `MCP_RUNNING`, `MCP_MODE`, `OFF`); `WindowBrand.tick` re-applies the icon only when the wanted one changes (vanilla, built-in, or `custom-icon.png` keyed by size and modification time) and calls `updateTitle` only when the suffix changes. `WindowTitleMixin` appends the suffix to `Minecraft.createTitle`. Custom icons are checked (PNG signature, square, 16-1024 px, 4 MB) with `NativeImage` before use; `SettingsScreen.onFilesDrop` imports a dropped PNG and `Blaze3D.openPath` opens the folder. The settings are read lazily through `Platform.configDir()` because the icon is set before the mod initializes.
- **Background mode**: a master switch plus the parts in `background.properties`. Mixins cancel `Minecraft.pauseIfInactive` (auto-pause when unfocused); cancel `MouseHandler.grabMouse` (automatic mouse grab) except within 0.5 seconds of the user's own key press or click; make `SoundEngine.calculateVolume` return 0 (always or only while unfocused); and hide toasts. In memory only; `options.txt` is not changed.
- **AI activity**: `McpProtocol` calls a listener before each tool; `Activity` keeps the last 5 calls (described as tool name plus key arguments, without `host` / `port`), drives the chat descriptions (rate limited; `SERVER` uses `ClientPacketListener.sendChat`, `LOCAL` uses `ChatComponent.addClientSystemMessage`) and the input lock (`lockMode`: manual MCP mode toggled by the `McpModeKey` key mapping, default Right Alt; or additionally 15 seconds after each call). `InputLockKeyboardMixin` / `InputLockMouseMixin` cancel the user's key presses, typed characters, mouse buttons, scrolling, movement and file drops while locked; releases always pass. `InputLockKeySyncMixin` also skips `KeyMapping.setAll()`, which re-reads the physical key state when a screen closes or the window regains focus, so held keys cannot slip through. The lock works on every screen, including the title screen. The toggle key is compared in the mixin itself because every other key is cancelled while locked. Key codes in 26.x are SDL scancodes (`InputConstants.KEY_RALT` = 230), not GLFW codes. MCP tools do not go through `KeyboardHandler` / `MouseHandler`, so they are not affected.
- **Path-finding**: `game/PathFinder` is a bounded A* over feet positions on the client thread (loaded chunks only, 40,000 nodes): walk (also diagonally when both sides are clear), jump up one block, drop up to three; avoids lava, fire, cactus, magma, berry bushes, cobwebs and powder snow. With `dig` it may also break soft blocks in the four cardinal directions (hardness up to 3, no block entities, nothing under a falling block). Closed wooden doors and fence gates (crossed along their facing axis) become steps with an `open` list; doors and gates are never dug. `PathFinder.Options` carries the `move-to` safety options: `avoidWater` (water is neither passable nor standable), `maxDrop`, and hostile mob positions sampled at planning time that add a cost penalty within `avoidMobs` blocks (a penalty, not a ban, so a path still exists when there is no way around). Without a full path it returns a partial one to the closest node. `MoveTools` walks each segment with `Movement.follow` (holding jump while in water so the player climbs out over an edge), digs with `BlockTools.digInPath` (aim, reach and line-of-sight checks as for `dig-block`), opens doors with `BlockTools.toggleOpenable` (waits for the server to confirm, tries both door halves), walks through and closes them, and re-plans up to 3 times when stuck. `pickup-nearby` reuses the same walk.
- **Batch work**: `tools/TaskTools` (`batch-dig`, `batch-place`, `inventory-transfer`) runs one player action at a time with a 250 ms pause and stops at the first failure. Before each block it looks for a standable spot within reach whose line of sight reaches the block (for placing: the exact face it places against) and walks there; `BlockTools.breakBlock` / `placeHeld` do the actual click and check the server kept the result. `batch-dig` refuses blocks next to lava or under sand/gravel outside the box and picks tools by `ItemStack.getDestroySpeed` and `isCorrectToolForDrops`. `inventory-transfer` uses shift-click for whole stacks and pick-up plus right-clicks for exact counts, then compares the inventory before and after.
- **Background jobs**: `tools/DigJob` is the smart mode of `batch-dig` (`plan` / `background`). `plan` runs the same survey on the client thread without acting. `background` starts a daemon thread that repeats: survey the area (classify every cell as dig, fill, kept wall/floor, or waiting next to fluid), fill the nearest water/lava source it can see, otherwise dig the highest block in reach or the nearest exposed one, walking with `MoveTools.Safety` (no water, at most a 1-block drop). Each step goes through the same `reachAndSee` / `BlockTools.breakBlock` / `placeHeld` as `batch-dig`. Health is watched every client tick (`TaskTools.tickJobs` from `ClientTickEvent.Post`), so damage interrupts the thread at once. While a job runs, `Activity.jobStarted` keeps the input lock on (leaving MCP mode or releasing the lock calls back and stops the job) and `McpProtocol.setCallGate` refuses every tool except reading tools, `send-chat`, `job-status`, `job-stop` and `batch-dig` `plan`. Clicks on a block side check that the side faces the eye (`BlockTools.facesEye`), so no tool clicks the far side of a block. Placing is the exception: `BlockTools.placeHeld(..., air, ...)` with `air` (the default of `place-block`, `batch-place` and the smart mode) sends `useItemOn` with a hit on the target spot itself, which the server accepts when the spot is replaceable and within reach; `TaskTools.Look.reachOnly` makes `reachAndSee` walk only within reach. The smart mode skips replaceable blocks (snow layers, grass) and picks up drops in and around the area every 2 minutes through `MoveTools.collect` with the safe walking options and a position filter.
- **World info**: `tools/WorldTools` (`world-time`, `scan-area`) only reads client state. Time comes from the 26.x world clock (`getOverworldClockTime`), sleep from the `bed_rule` environment attribute, the moon from `moon_phase`; it samples twice to tell whether time is passing. Through ViaVersion and right after a death the client may hold an old time until the next update. `scan-area` marks a dark spot where a zombie could spawn on the block (`isValidSpawn`) and the block light is at or below the dimension's monster limit; "right now" also needs raw brightness 7 or less.
- **Crafting and special menus**: `CraftTools` plans from the client recipe book (`ClientRecipeBook`), tries `handlePlaceRecipe` first and falls back to placing ingredients by hand with normal window clicks; it never sends a recipe the server did not unlock. `WindowDetails` adds the player inventory slot ranges and the state of furnaces, brewing stands, anvils, enchanting tables, stonecutters, looms and crafters to `get-window`; `click-window` modes `option` and `toggle` press their buttons the same way the vanilla screens do.
- **Settings screen is for the user only**: `ScreenTools` refuses to operate `SettingsScreen`, so the AI cannot turn MCP off, change the port or turn off the privacy protection.
- **Plain text first**: screens are read element by element as text (`ScreenTools` walks the `Screen`'s renderables / children); buttons are pressed through `onPress` with Enter and text fields filled with `setValue`, the same path as a player's input. Screenshots are only for when the look matters.
- **NeoForge**: the entry point `neoforge/AdvancedDummyNeoForge` (`@Mod`, client only) calls the shared code and forwards NeoForge events (client ticks, chat, GUI and screen rendering, shutdown). The modId is `abmpt_advanceddummy` (FML does not allow hyphens); `namespace = "abmpt-advanceddummy"` in `neoforge.mods.toml` keeps the resource and config paths. `platform/Platform` wraps the loader-specific config directory.
- **Loopback**: NeoForge sets `java.net.preferIPv6Addresses=system`, so `InetAddress.getLoopbackAddress()` may return `::1`; `McpHttpServer` binds the configured address (default `127.0.0.1`) explicitly.
- Minecraft 26.x is no longer obfuscated: the code compiles against Mojang's names and mixins need no refmap. MixinExtras is not on the compile classpath, so mixins only use `@Inject` / `@Redirect` / `@Accessor` / `@Invoker`; accessor methods are prefixed `advanceddummy$`.

## Layout

| Path | Contents |
|---|---|
| `src/main/java/.../neoforge/AdvancedDummyNeoForge.java` | NeoForge entry point; `META-INF/neoforge.mods.toml` |
| `.../AdvancedDummyClient.java` | Shared start-up: loads the config, registers message capture and tools, starts MCP |
| `.../activity/` | `Activity` (recent calls, chat descriptions, input lock; no Minecraft dependency), `ActivityConfig` (`activity.properties`), `ActivityHud` (top-right log) |
| `.../DummyConfig.java` | `config/abmpt-advanceddummy/config.properties` (MCP on/off, default off; port; background mode) and `token` (`abmpt-advanced_` + 32 bytes in hexadecimal) |
| `.../McpService.java` | Starts and stops the MCP server and tracks its status and errors; the settings screen uses it to restart in place |
| `.../ui/SettingsScreen.java`, `FlatWidgets.java` | In-game settings in a flat dark style (sidebar categories, section rows, no vanilla button sprites; the button on the Options screen is added by `mixin/OptionsScreenMixin`, the icon-only button on the title screen by `mixin/TitleScreenMixin`, which re-centers the whole 20x20 icon row with the vanilla spacing; its sprite `textures/gui/sprites/icon/settings.png` is 16x16 pixel art drawn to match the vanilla icons, not a downscaled mod icon); texts in `assets/abmpt-advanceddummy/lang/` (en_us, zh_tw); `McpClientConfig` builds the Claude Code / Codex / Gemini CLI snippets and the complete Google Antigravity `mcp_config.json` for the copy buttons (laid out in two columns) |
| `.../BackgroundMode.java` | Background mode (mixins: `MinecraftMixin`, `MouseHandlerMixin`, `SoundEngineMixin`, `ToastManagerMixin`) |
| `.../mixin/` | Background mode and toast capture, skipping the accessibility onboarding (`GuiOnboardingMixin`) and the third-party online play warning (`MultiplayerWarningMixin`), sound and particle capture (`EffectCaptureMixin`), input lock (`InputLock*Mixin`), window icon and title (`WindowBrandMixin`, `WindowTitleMixin`, `WindowAccessor`), and `*Accessor` interfaces for private fields (display entities, screen widgets, books, death screen, item cooldowns, HUD...) |
| `.../mcp/` | MCP protocol (`McpProtocol`), HTTP (`McpHttpServer`), security checks (`HttpGuard`), argument and schema helpers. No Minecraft dependency (`McpHttpServer` only needs Netty) |
| `.../game/` | `MessageLog` (plain Java), `ChatCapture`, `ToastCapture`, `ClientThread`, `Texts` (Component to plain / tagged / JSON text and buttons), `Items` (item descriptions and component SNBT), `Digging` (dig progress, advanced every tick by `MinecraftMixin` in `continueAttack`), `EffectLog` (sounds and particles), `Movement` (key-based movement and waypoint following), `PathFinder` (A* for `move-to` and `pickup-nearby`) |
| `.../chat/` | Unsigned chat (replaces No Chat Reports; always on, its own mixin config `abmpt-advanceddummy-chat.mixins.json`): `ClientPacketListenerMixin` cancels `prepareKeyPair` / `setKeyPair` (no key, no chat session, so chat and commands take vanilla's unsigned path) and the insecure-server toast in `handleLogin`; `ChatTrustLevelMixin` drops the Not Secure / Modified chat tags |
| `.../privacy/` | Fewer outgoing connections (an independent package unrelated to MCP): its own entry point `PrivacyClient`, settings in `privacy.properties`, mixin config `abmpt-advanceddummy-privacy.mixins.json` (applied or not by `PrivacyMixinPlugin` according to the setting), and `LocalUserApiService`, which replaces the account service |
| `.../tools/` | Tool groups: `StatusTools`, `ConnectionTools`, `ChatTools`, `WindowTools`, `HudTools`, `ItemTools`, `BlockTools`, `EntityTools`, `EffectTools`, `ScreenTools` (screens, dialogs, anvil), `BookTools`, `MoveTools` (`move-to`, `press-keys`, `pickup-nearby`), `TaskTools` (`batch-dig`, `batch-place`, `inventory-transfer`), `DigJob` (smart mode of `batch-dig`, `job-status`, `job-stop`), `WorldTools` (`world-time`, `scan-area`), `CraftTools` (`craft`), `ScreenshotTool`; `WindowDetails` (special menu states for `get-window`); `PlayerState` (effects, attributes and cooldowns for bot-status); shared helpers in `ToolSupport` |
| `src/test/` | JUnit unit tests (no game needed): protocol, HTTP checks, message log, restarting the MCP server on the same port, config defaults, activity log, MCP client config snippets |
| `tools/McDevSetup.java` | Downloads the client, libraries (and assets) from Mojang into `.mc/` |
| `tools/run-neoforge.ps1` | Starts the NeoForge development client |

The Fabric version (with `tools/run-client.ps1`) is kept on the `legacy/fabric` branch and is no longer maintained.

`.mc/` (Mojang's files) and `run/` (the game directory, including the token) are not under version control.

## Building

Requires Java 25 and Maven.

```powershell
java tools/McDevSetup.java 26.3           # first time: download the client and libraries into .mc/repo (for compiling)
mvn package                                # compile, run unit tests, write target/abmpt-advanceddummy-<version>.jar
```

`pom.xml` references `com.mojang:minecraft-client` in `.mc/repo` as `provided` (the pom generated by `McDevSetup` lists every library), plus NeoForge's universal jar, the FML loader, the event bus, `mergetool:api` (`Dist`), `maven-artifact` and `sponge-mixin`, all `provided` without transitive dependencies. `sponge-mixin` is only published on `maven.fabricmc.net`.

## Continuous integration

`.github/workflows/build.yml` runs on every push to `main`:

1. Checks that the pom version is `X.Y.Z-SNAPSHOT` and sets the build version to `<pom version>-<run number>`, for example `1.0.1-SNAPSHOT-42`. The jar name, the version shown in game (`neoforge.mods.toml`) and the release tag all use it.
2. Downloads the Minecraft client and libraries with `tools/McDevSetup.java` (only for compiling; nothing from Mojang is packaged or published) and runs `mvn package` with the unit tests.
3. Fails if the jar contains Minecraft or NeoForge classes, then writes `SHA256SUMS`.
4. Creates a GitHub pre-release with the jar and checksums (title with the Taiwan date) and keeps only the 10 newest `X.Y.Z-SNAPSHOT-N` pre-releases.

Only the automatic `GITHUB_TOKEN` is used; only the pre-release job can write; third-party actions are pinned to commit SHAs. Other branches and tags are not built, and there is no release workflow for final versions yet.

## Development client

First time: download the assets and install NeoForge with its official installer (both stay in `.mc/`, outside version control):

```powershell
java tools/McDevSetup.java 26.3 --assets   # also download the assets (about 600 MB)
Set-Content .mc\neoforge\launcher_profiles.json '{"profiles":{}}'
java -jar <neoforge-26.3.0.119-installer.jar> --install-client .mc\neoforge
```

Then:

```powershell
.\tools\run-neoforge.ps1                      # build and start with the offline account AdvDummy, MCP on port 3411
.\tools\run-neoforge.ps1 -Username Foo -Server 127.0.0.1:25565 -Port 3412 -SkipBuild
```

The script reads the installed version files, builds the classpath and starts `net.neoforged.fml.startup.Client` directly. The game directory is `run/neoforge/`; the script turns MCP on and writes the port into its `config.properties` (port 3411 by default, so it does not clash with a game on 3410). The token is in `run/neoforge/config/abmpt-advanceddummy/token`.

When changing the Minecraft or NeoForge version, update `pom.xml` (`neoforge.version`, `fml.version`, `bus.version`), the version range in `neoforge.mods.toml`, `$NeoVersion` in `tools/run-neoforge.ps1` and the default version in `tools/McDevSetup.java`. Minecraft also renames APIs between minor versions (for example 26.4 renamed `FormattedText.visit(consumer, style)` to `visitUnbounded`).

## License

- `AGPL-3.0-or-later`. Every source file starts with `SPDX-License-Identifier: AGPL-3.0-or-later`.
- Never put Minecraft code, decompiled content or assets in the repository; `.mc/` stays local.
