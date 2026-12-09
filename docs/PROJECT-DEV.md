# Development Guide

> Last modified: 2026-12-10 | Base commit: 4b37242

English | [繁體中文](PROJECT-DEV.zh-TW.md)

See also: [MCP tools](MCP-TOOLS.md). When adding or changing a tool, update both `MCP-TOOLS.md` (English) and `MCP-TOOLS.zh-TW.md` (Traditional Chinese). Every document has an English version (the plain file name) and a Traditional Chinese version (`.zh-TW.md`); change both together.

## Architecture

```
AI client ──HTTP POST /mcp (JSON-RPC, 127.0.0.1 + Bearer token)──► McpHttpServer (Netty)
                                                             │ virtual threads
                                                             ▼
                                                       McpProtocol ──► tools/*
                                                                         │ ClientThread.call (runs on the client thread)
                                                                         ▼
                                                                  Minecraft client state
Fabric message events ──► ChatCapture ──► MessageLog (ring buffer, id cursor, waitFor)
Sound / particle packets ──► EffectCaptureMixin ──► EffectLog (up to 1000 entries, separate from messages)
START_CLIENT_TICK ──► Movement (re-presses the movement keys every tick, walks toward the target)
```

- **Own MCP implementation** instead of the official Java SDK (which brings about 9.6 MB of Jackson, Reactor and Jetty). Tools only; sessionless Streamable HTTP: one JSON-RPC message per POST answered directly with `application/json`, 202 for notifications, 405 for GET.
- **HTTP on Netty**: Minecraft already ships `netty-codec-http`, while the launcher's bundled Java may lack `jdk.httpserver`.
- **Security**: bound to `127.0.0.1` only; the token is compared in constant time after SHA-256; `Host` must be localhost with this server's port and `Origin`, if present, must be local (against DNS rebinding); 1 MB body limit. The token is never logged.
- **Threads**: game state may only be touched on the client thread, so tools queue work with `ClientThread.call` and wait (10-second timeout); waiting for messages, `settleMs` and similar run on MCP's virtual threads without blocking the game.
- **Background mode**: mixins cancel `Minecraft.pauseIfInactive` (auto-pause when unfocused) and `MouseHandler.grabMouse`, and make `SoundEngine.calculateVolume` return 0. In memory only; `options.txt` is not changed.
- **Settings screen is for the user only**: `ScreenTools` refuses to operate `SettingsScreen`, so the AI cannot turn MCP off, change the port or turn off the privacy protection.
- **Plain text first**: screens are read element by element as text (`ScreenTools` walks the `Screen`'s renderables / children); buttons are pressed through `onPress` with Enter and text fields filled with `setValue`, the same path as a player's input. Screenshots are only for when the look matters.
- Minecraft 26.x is no longer obfuscated and Fabric's intermediary is `0.0.0`, so Loom's name mapping is not needed: the code compiles against Mojang's names and mixins need no refmap. MixinExtras is not on the compile classpath, so mixins only use `@Inject` / `@Redirect` / `@Accessor` / `@Invoker`; accessor methods are prefixed `advanceddummy$`.

## Layout

| Path | Contents |
|---|---|
| `src/main/java/.../AdvancedDummyClient.java` | Entry point: loads the config, registers message capture and tools, starts MCP |
| `.../DummyConfig.java` | `config/abmpt-advanceddummy/config.properties` (MCP on/off, port, background mode) and `token` (`abmpt-advanced_` + 32 bytes in hexadecimal) |
| `.../McpService.java` | Starts and stops the MCP server and tracks its status and errors; the settings screen uses it to restart in place |
| `.../ui/SettingsScreen.java`, `FlatWidgets.java` | In-game settings in a flat dark style (sidebar categories, section rows, no vanilla button sprites; the button on the Options screen is added by `mixin/OptionsScreenMixin`); texts in `assets/abmpt-advanceddummy/lang/` (en_us, zh_tw) |
| `.../BackgroundMode.java` | Background mode (mixins: `MinecraftMixin`, `MouseHandlerMixin`, `SoundEngineMixin`, `ToastManagerMixin`) |
| `.../mixin/` | Background mode and toast capture, skipping the accessibility onboarding (`GuiOnboardingMixin`) and the third-party online play warning (`MultiplayerWarningMixin`), sound and particle capture (`EffectCaptureMixin`), and `*Accessor` interfaces for private fields (display entities, screen widgets, books, death screen, item cooldowns, HUD...) |
| `.../mcp/` | MCP protocol (`McpProtocol`), HTTP (`McpHttpServer`), security checks (`HttpGuard`), argument and schema helpers. No Minecraft dependency (`McpHttpServer` only needs Netty) |
| `.../game/` | `MessageLog` (plain Java), `ChatCapture`, `ToastCapture`, `ClientThread`, `Texts` (Component to plain / tagged / JSON text and buttons), `Items` (item descriptions and component SNBT), `Digging` (dig progress, advanced every tick by `MinecraftMixin` in `continueAttack`), `EffectLog` (sounds and particles), `Movement` (key-based movement) |
| `.../chat/` | Unsigned chat (replaces No Chat Reports; always on, its own mixin config `abmpt-advanceddummy-chat.mixins.json`): `ClientPacketListenerMixin` cancels `prepareKeyPair` / `setKeyPair` (no key, no chat session, so chat and commands take vanilla's unsigned path) and the insecure-server toast in `handleLogin`; `ChatTrustLevelMixin` drops the Not Secure / Modified chat tags |
| `.../privacy/` | Fewer outgoing connections (an independent package unrelated to MCP): its own entry point `PrivacyClient`, settings in `privacy.properties`, mixin config `abmpt-advanceddummy-privacy.mixins.json` (applied or not by `PrivacyMixinPlugin` according to the setting), and `LocalUserApiService`, which replaces the account service |
| `.../tools/` | Tool groups: `StatusTools`, `ConnectionTools`, `ChatTools`, `WindowTools`, `HudTools`, `ItemTools`, `BlockTools`, `EntityTools`, `EffectTools`, `ScreenTools` (screens, dialogs, anvil), `BookTools`, `MoveTools`, `ScreenshotTool`; `PlayerState` (effects, attributes and cooldowns for bot-status); shared helpers in `ToolSupport` |
| `src/test/` | JUnit unit tests (no game needed): protocol, HTTP checks, message log, restarting the MCP server on the same port |
| `tools/McDevSetup.java` | Downloads the client, libraries (and assets) from Mojang into `.mc/` |
| `tools/dev-client/pom.xml`, `tools/run-client.ps1` | Start the development client |

`.mc/` (Mojang's files) and `run/` (the game directory, including the token) are not under version control.

## Building

Requires Java 25 and Maven.

```powershell
java tools/McDevSetup.java 26.3           # first time: download the client and libraries into .mc/repo (for compiling)
mvn package                                # compile, run unit tests, write target/abmpt-advanceddummy-<version>.jar
```

`pom.xml` references `com.mojang:minecraft-client` in `.mc/repo` as `provided` (the pom generated by `McDevSetup` lists every library), plus Fabric Loader and the Fabric API modules in use. The all-in-one `fabric-api` cannot be a Maven dependency (its `fabric-api-deprecated` is not on Maven), so individual modules are listed; when using a new module, take its version from `fabric-api-<version>.pom`.

## Development client

```powershell
java tools/McDevSetup.java 26.3 --assets   # first time: also download the assets (about 600 MB)
.\tools\run-client.ps1                      # build and start with the offline account AdvDummy
.\tools\run-client.ps1 -Username Foo -Server 127.0.0.1:25565 -SkipBuild
```

The script starts Knot (`KnotClient`) directly instead of Loom's `runClient`; the game directory is `run/`, and this mod and Fabric API go into `run/mods/`. The token is in `run/config/abmpt-advanceddummy/token`.

When changing the Minecraft or Fabric version, update `pom.xml` (including each Fabric API module version), `tools/dev-client/pom.xml` (the Loader's library versions are in `fabric-loader-<version>.json` on `maven.fabricmc.net`), `tools/run-client.ps1` (Fabric API) and the default version in `tools/McDevSetup.java`. Minecraft also renames APIs between minor versions (for example 26.4 renamed `FormattedText.visit(consumer, style)` to `visitUnbounded`).

## License

- `AGPL-3.0-or-later`. Every source file starts with `SPDX-License-Identifier: AGPL-3.0-or-later`.
- Never put Minecraft code, decompiled content or assets in the repository; `.mc/` stays local.
