<img src="src/main/resources/assets/abmpt-advanceddummy/icon.png" alt="" width="96" align="right">

# ABMPT-AdvancedDummy

> Last modified: 2026-12-10 | Base commit: 4d659b7

English | [繁體中文](README.zh-TW.md)

> [!WARNING]
> **Proof of concept. Do not use in production.** The mod lets a local AI play the game as you through MCP (chat, run commands, click GUIs, take screenshots). The server only listens on `127.0.0.1` and requires a token, but any local program with the token can control this client. Use it only in a development and test environment.

Runs an MCP server inside a real Minecraft client (Fabric) so that AI agents (Claude Code, Codex CLI, Gemini CLI and others) can do plugin acceptance tests as a real player. Tool names and parameters follow [ABMPT-TestDummy](https://github.com/Sparxilium-Network/ABMPT-TestDummy), so the same test scripts run on both. It also does what TestDummy cannot: read and operate any screen as plain text (server dialogs, anvil rename, confirm, disconnect, death, books), walk with the movement keys, record the sounds and particles the server plays, full item components, player effects and attributes, more GUI click modes, and screenshots.

- Supported: Minecraft **26.3**, Fabric Loader 0.20.1 or later, Fabric API. Other server versions are handled by ViaVersion on the server.
- Bundles [No Chat Reports](https://modrinth.com/mod/no-chat-reports) (WTFPL, Jar-in-Jar): chat messages are not signed and telemetry is off. If you installed No Chat Reports yourself, Fabric Loader uses the newer copy (yours when the versions are equal) and never loads it twice.
- Runs in background mode by default: when the window is unfocused or minimized there is no pause menu, the mouse is never grabbed, there is no sound and no toasts (advancements, tutorials, recipes and system toasts are still recorded in the message log).
- Skips the accessibility onboarding screen at startup, and the "Third-Party Online Play" warning when you click Multiplayer (neither changes `options.txt`).
- Your launcher handles the account; the mod never touches account credentials.

## Installation

1. Create a Minecraft 26.3 Fabric instance in your launcher and install Fabric API.
2. Put `abmpt-advanceddummy-<version>.jar` into the instance's `mods/` folder.
3. Start the game. The first start creates `config/abmpt-advanceddummy/token` (the access token) and `config.properties`.

## Setting up the AI client

The MCP endpoint is `http://127.0.0.1:3410/mcp`, authenticated with `Authorization: Bearer <token>`. Tokens look like `abmpt-advanced_` followed by 64 hexadecimal characters (plain hexadecimal tokens created by earlier versions still work).

The easiest way: in the game, open Options → ABMPT-AdvancedDummy… and click "Copy MCP Config". The whole entry, including the token, is copied to the clipboard; paste it into `mcpServers` in your `.mcp.json`. Or write it yourself and keep the token in an environment variable:

```json
{
  "mcpServers": {
    "abmpt-advanced": {
      "type": "http",
      "url": "http://127.0.0.1:3410/mcp",
      "headers": { "Authorization": "Bearer ${ABMPT_ADVANCEDDUMMY_TOKEN}" }
    }
  }
}
```

Never commit a file that contains the token (add `.mcp.json` to `.gitignore`).

### In-game settings

Options → "ABMPT-AdvancedDummy…" at the bottom: MCP status (the address it is running on, or why it is not, such as the port being in use), MCP on/off and port, Copy MCP Config, background mode and Block Mojang Services. MCP and background mode take effect when you press Apply or Done; Block Mojang Services needs a game restart. The screen is for you only: MCP tools can read it but not change it.

Settings are stored in `config/abmpt-advanceddummy/config.properties`:

| Setting | Default | Description |
|---|---|---|
| `mcpEnabled` | `true` | Start the MCP server |
| `port` | `3410` | MCP port (always bound to 127.0.0.1) |
| `backgroundMode` | `true` | No pause menu, no mouse grab and no sound when unfocused or minimized |

### Fewer outgoing connections

`blockMojangServices` in `config/abmpt-advanceddummy/privacy.properties` (default `true`; restart the game after changing it). Independent of MCP. When on, the client does not contact Mojang for:

- Telemetry, reporting, Realms, friends and presence (the Realms and friends buttons on the title screen are grayed out)
- Account properties (decided locally: servers and chat allowed), the player block list and the server block list
- The chat-signing key: not fetched at startup, only after joining a server and only if No Chat Reports allows signing

What still connects: service discovery, the public keys used to verify signatures, your own profile (skin), and, on online-mode servers, the login check and skin downloads.

The tool list is in [docs/MCP-TOOLS.md](docs/MCP-TOOLS.md).

## License

Licensed under the GNU AGPL v3.0 or later (`AGPL-3.0-or-later`).

Minecraft is a trademark of Mojang Studios / Microsoft. This project is not an official Minecraft product and is not affiliated with Mojang or Microsoft. It contains and distributes no Minecraft code or assets.
