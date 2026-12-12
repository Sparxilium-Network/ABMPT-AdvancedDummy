<div align="center">

<img src="src/main/resources/assets/abmpt-advanceddummy/icon.png" alt="ABMPT-AdvancedDummy" width="128" height="128">

# ABMPT-AdvancedDummy

English | [繁體中文](README.zh-TW.md)

</div>

> Last modified: 2026-12-13 | Base commit: 1686031

> [!WARNING]
> **Proof of concept. Do not use in production.** The mod lets a local AI play the game as you through MCP (chat, run commands, click GUIs, take screenshots). By default the server only listens on `127.0.0.1` and requires a token, but any local program with the token can control this client. If you bind it to a network address, the token travels as plain HTTP; do that only on a trusted network. Use it only in a development and test environment.

Runs an MCP server inside a real Minecraft client (NeoForge) so that AI agents (Claude Code, Codex CLI, Gemini CLI and others) can do plugin acceptance tests as a real player. Tool names and parameters follow [ABMPT-TestDummy](https://github.com/Sparxilium-Network/ABMPT-TestDummy), so the same test scripts run on both. It also does what TestDummy cannot: read and operate any screen as plain text (server dialogs, anvil rename, confirm, disconnect, death, books), walk with the movement keys along a found path (opening wooden doors, optionally avoiding water, big drops and monsters, or digging through leaves and soft blocks) and pick up drops, dig out or build a whole area block by block like a player (picking the right tool, refilling blocks), dig out up to a 64 × 64 area in the background after a single call (filling water and lava first, keeping walls so nothing floods in, never getting stuck, picking up drops on the way), place blocks by air placement (no supporting block or line of sight needed; can be turned off to place exactly like a player), move items to and from chests by exact count, read the game time, weather and whether a bed works, summarise the terrain around the player (ground height, water, lava, drops, dark spots where monsters spawn), craft with the recipe book or by hand, read furnaces, brewing stands, enchanting tables and other special menus as text, explain why a block could not be placed, record the sounds and particles the server plays, full item components, player effects and attributes, more GUI click modes, and screenshots.

- Supported: Minecraft **26.3**, NeoForge 26.3.0 or later (26.3.x). Other server versions are handled by ViaVersion on the server. The older Fabric version is kept on the `legacy/fabric` branch and is no longer maintained.
- Unsigned chat (built in, replaces No Chat Reports): the chat-signing key is never fetched, so chat messages and commands are sent unsigned, and the "Not Secure" / "Modified" chat markers and the "chat messages can't be verified" toast are hidden. Servers that enforce secure chat (`enforce-secure-profile=true` in online mode) may refuse chat from this client.
- Runs in background mode by default: no pause menu when the window is unfocused or minimized, no automatic mouse grab (clicking the game or pressing a key yourself still grabs it), no sound while the window is unfocused, and no toasts (advancements, tutorials, recipes and system toasts are still recorded in the message log). Each part can be switched separately in the settings, including muting always or not at all; the default mutes only while unfocused.
- Skips the accessibility onboarding screen at startup, and the "Third-Party Online Play" warning when you click Multiplayer (neither changes `options.txt`).
- Your launcher handles the account; the mod never touches account credentials.

## Installation

1. Create a Minecraft 26.3 NeoForge instance in your launcher.
2. Put `abmpt-advanceddummy-<version>.jar` into the instance's `mods/` folder.
3. Start the game. The first start creates `config/abmpt-advanceddummy/token` (the access token), `config.properties` and `activity.properties`.
4. **MCP is off by default.** Open Options → ABMPT-AdvancedDummy… (or Mods → ABMPT-AdvancedDummy → Config), turn MCP on and press Apply.

## Setting up the AI client

The MCP endpoint is `http://127.0.0.1:3410/mcp` (or the bind address you set, see below), authenticated with `Authorization: Bearer <token>`. Tokens look like `abmpt-advanced_` followed by 64 hexadecimal characters (plain hexadecimal tokens created by earlier versions still work).

The easiest way: in the game, open Options → ABMPT-AdvancedDummy… and click the row for your AI client. The whole entry, including the token, is copied to the clipboard:

| Row | Paste into |
|---|---|
| Claude Code | `mcpServers` in `.mcp.json` |
| Codex | `~/.codex/config.toml` (a `[mcp_servers.abmpt-advanced-dummy]` section with `tool_timeout_sec = 120`) |
| Gemini CLI | `mcpServers` in Gemini CLI `settings.json` (`httpUrl`, `timeout` 120000 ms); not for Antigravity |
| Antigravity | A complete `mcp_config.json` for Google Antigravity (`serverUrl`, `timeoutSeconds` 120), see below |

Or write it yourself and keep the token in an environment variable:

```json
{
  "mcpServers": {
    "abmpt-advanced-dummy": {
      "type": "http",
      "url": "http://127.0.0.1:3410/mcp",
      "headers": { "Authorization": "Bearer ${ABMPT_ADVANCEDDUMMY_TOKEN}" }
    }
  }
}
```

Never commit a file that contains the token (add `.mcp.json` to `.gitignore`).

#### Google Antigravity

Antigravity does not read the Gemini CLI format: it needs `serverUrl` (not `httpUrl`) and `timeoutSeconds` in seconds (not `timeout` in milliseconds). The **Antigravity** row copies a complete `mcp_config.json`:

```json
{
  "mcpServers": {
    "abmpt-advanced-dummy": {
      "serverUrl": "http://127.0.0.1:3410/mcp",
      "headers": {
        "Authorization": "Bearer <token>"
      },
      "timeoutSeconds": 120,
      "disabled": false
    }
  }
}
```

The address, port and token come from the running MCP server. Where to put it, pick one of three:

1. **One workspace, no config yet (recommended)**: create the folder `.agents` in the workspace root and save the copied text as `.agents/mcp_config.json`. It applies only to that workspace.
2. **One workspace that already has `.agents/mcp_config.json`**: do not overwrite it. Copy only the `"abmpt-advanced-dummy": { … }` entry into its existing `mcpServers` object (add a comma after the entry before it), so the other servers stay.
3. **Every workspace**: merge the entry the same way into the global `~/.gemini/config/mcp_config.json` (on Windows `%USERPROFILE%\.gemini\config\mcp_config.json`). This affects all projects; prefer 1 or 2.

Then reload the MCP servers in Antigravity (or restart it); it should list 42 tools. Add `.agents/mcp_config.json` to the workspace `.gitignore`, because it contains the token.

**Approval prompts**: Antigravity asks before each MCP tool call by default. To stop asking for this server only, add the allow rule `mcp(abmpt-advanced-dummy/*)` in Antigravity's own permission settings (in the app: Settings → General → Global Permissions; in the CLI: its permissions settings). Antigravity documents no workspace-level permission file, so this mod does not write one. Do not use broader rules such as `mcp(*)`, which would also allow every other MCP server.

### In-game settings

The ABMPT icon button at the end of the icon row on the title screen (next to Mods, Friends, Language and Accessibility), Options → "ABMPT-AdvancedDummy…" at the bottom, or the Config button in the NeoForge mod list opens a flat dark settings screen with four categories in the sidebar. **MCP server**: status (the address it is running on, or why it is not, such as the port being in use), MCP on/off, port, bind address, allowed clients, and copy buttons for Claude Code, Codex, Gemini CLI and Google Antigravity. **AI Activity**: the activity log, chat descriptions and the input lock (see below). **Client**: background mode and Block Mojang Services. **Window**: when to replace the window icon and title, and the custom icon (see below). Click a row to toggle or cycle it; Apply and Done are in the bottom-right corner. Everything except Block Mojang Services takes effect when you press Apply or Done; Block Mojang Services needs a game restart. The screen is for you only: MCP tools can read it but not change it.

Settings are stored in `config/abmpt-advanceddummy/config.properties`:

| Setting | Default | Description |
|---|---|---|
| `mcpEnabled` | `false` | Start the MCP server |
| `port` | `3410` | MCP port |
| `bindAddress` | `127.0.0.1` | IP address the MCP server listens on (an IP, not a host name). `127.0.0.1` is reachable only from this computer; a LAN address such as `192.168.1.20` lets other computers connect if they are in `allowedClients`; `0.0.0.0` listens on every network adapter, including VPN and virtual adapters. Anything other than a loopback address shows a red warning in the settings screen and a warning in the log, because the token is sent as plain HTTP. An address that is not on this computer shows the error in the status line |
| `allowedClients` | (empty) | Other computers that may connect: IP addresses or networks (CIDR), comma-separated, for example `192.168.1.50, 192.168.1.0/24`. This computer (loopback, the bind address and its own adapter addresses; WSL connections forwarded through this computer count too) is always allowed. Other connections are closed right away and logged once per address |
| `backgroundMode` | `true` | Master switch for background mode; the parts are in `background.properties` |

`background.properties` (only used while `backgroundMode` is on):

| Setting | Default | Description |
|---|---|---|
| `noPause` | `true` | No pause menu when unfocused or minimized |
| `sound` | `UNFOCUSED` | Mute: `ALWAYS`, `UNFOCUSED` (sound comes back when you switch to the game) or `OFF`. Your volume options are not changed; server sounds are still recorded for `read-effects` |
| `hideToasts` | `true` | Hide toasts (still recorded in the message log) |
| `noAutoGrab` | `true` | Do not grab the mouse when joining a server or closing a screen; your own click or key press still grabs it |

### AI activity

Stored in `config/abmpt-advanceddummy/activity.properties`:

| Setting | Default | Description |
|---|---|---|
| `hud` | `FADE` | Activity log in the top right corner: the last 5 tool calls (tool name and key arguments; connection addresses are never shown). `FADE` hides each line after 10 seconds, `PINNED` keeps them, `OFF` hides the log |
| `chatTarget` | `OFF` | Describe each action in chat as `[AI] …`. `LOCAL` shows it only in your own chat; `SERVER` really sends it as a chat message (other players see it, it shows up in `read-chat`, rate limited to one message per second and no repeats within 3 seconds; `send-chat` itself is not described) |
| `chatScope` | `ACTIONS` | `ACTIONS` skips read-only tools (`read-chat`, `get-screen`, `bot-status` and so on); `ALL` describes every call |
| `lockMode` | `MANUAL` | Locks your keyboard, mouse clicks, scrolling and mouse movement so you cannot disturb a test by accident. `MANUAL`: press the **MCP mode** key (default **Right Alt**, change it in Controls under ABMPT-AdvancedDummy) to enter MCP mode right away and again to leave; a notice stays in the top right. `AUTO`: as `MANUAL`, plus a 15-second lock after each MCP tool call, which the same key releases until the next call. `OFF`: never lock. The AI can use its tools in any mode. Releasing keys and buttons always goes through, so nothing gets stuck. (The older `inputLock=true/false` is read as `AUTO`/`OFF`.) |

### Window icon and title

`config/abmpt-advanceddummy/window.properties` (also in the settings screen under Window; takes effect within a second):

| Setting | Default | Description |
|---|---|---|
| `icon` | `ALWAYS` | When the window and taskbar use the ABMPT Advanced Dummy icon (or your custom icon) instead of the grass block: `ALWAYS`, `MCP_RUNNING` (while the MCP server runs or MCP mode is on), `MCP_MODE` (only in MCP mode) or `OFF` |
| `title` | `ALWAYS` | When the window title ends with `· ABMPT Advanced Dummy`, plus `[MCP on]` while the MCP server runs or `[MCP mode]` in MCP mode; same values as `icon` |

The old `brand=true` / `false` is read as `ALWAYS` / `OFF` for both.

**Custom icon**: drag a PNG onto the settings screen to import it, or put it in `config/abmpt-advanceddummy/` as `custom-icon.png` (the Custom icon row opens that folder). It must be square and 16 to 1024 pixels (at most 4 MB); an invalid file is ignored and the built-in icon is used. Restore in the Built-in icon row deletes it.

### Fewer outgoing connections

`blockMojangServices` in `config/abmpt-advanceddummy/privacy.properties` (default `true`; restart the game after changing it). Independent of MCP. When on, the client does not contact Mojang for:

- Telemetry, reporting, Realms, friends and presence (the Realms and friends buttons on the title screen are grayed out)
- Account properties (decided locally: servers and chat allowed), the player block list and the server block list

What still connects: service discovery, the public keys used to verify signatures, your own profile (skin), and, on online-mode servers, the login check and skin downloads.

The tool list is in [docs/MCP-TOOLS.md](docs/MCP-TOOLS.md).

## License

Licensed under the GNU AGPL v3.0 or later (`AGPL-3.0-or-later`).

Minecraft is a trademark of Mojang Studios / Microsoft. This project is not an official Minecraft product and is not affiliated with Mojang or Microsoft. It contains and distributes no Minecraft code or assets.
