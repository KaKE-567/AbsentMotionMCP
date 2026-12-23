# AbsentMotion MCP on Android and desktop

For Google-hosted Antigravity sessions see the [Android Cloud Mode and optional Termux bridge](ANTIGRAVITY_CLOUD.md).

This branch adds remote editing to AbsentMotion. It edits the project in the running app. The APK contains the editor and MCP server. Your AI client supplies the model and decides which edits to make.

## 1. Start the server

1. Open the latest successful [APK run on mcp-server](https://github.com/KaKE-567/AbsentMotionMCP/actions/workflows/apk.yml?query=branch%3Amcp-server) while signed into GitHub. Download absentmotion-mcp-arm64 under Artifacts and unzip it. The ARM64 compat APK installs as AbsentMotion MCP (app.absentmotion.mcp), separate from AbsentMotion Test (app.absentmotion.test). Both can stay installed. Each has private app data. In AbsentMotion Test select Settings → Backup → Back up all projects. Save to a shared folder. In the new AbsentMotion MCP app select Settings → Backup → Restore from backup. Check your media, fonts and playback before relying on the copy. Keep the original app and backups. Stop its tunnel before connecting to the new one. [Signing and future upgrades](MCP_SIGNING.md).
2. In **AbsentMotion MCP**, enable **Settings → Advanced → MCP server**. Open **Connection details** for the port and token. Use the build from this fork on desktop too.
3. In Termux on the same phone, use `http://127.0.0.1:8615/mcp`. If you changed the port, use the new one. On another device on the same trusted Wi-Fi, use the address shown in the dialog. Keep the app running.

The server listens on all interfaces while enabled. Using localhost for the client does not change that. The connection uses plain HTTP and the token permits project changes and access to media visible to the app. Keep the token out of chat, public repositories and shell history. Avoid port forwarding and switch the server off after use. A client connected to a cloud model may send it tool responses, including previews.

## 2. Check the connection from Termux

If you already have this branch, run the commands from the repository root. To try just the client in Termux, download the example and guide to a new directory. Review the script before running it.

```bash
pkg install python curl
mkdir -p "$HOME/absentmotion-client"/{examples,docs}
cd "$HOME/absentmotion-client"
base=https://raw.githubusercontent.com/KaKE-567/AbsentMotionMCP/mcp-server
curl -fL "$base/examples/mcp_motion.py" -o examples/mcp_motion.py
curl -fL "$base/docs/MCP_SKILL.md" -o docs/MCP_SKILL.md
```

Enter the token locally in Bash. The prompt hides your input.

```bash
read -rsp 'MCP token: ' AM_MCP_TOKEN
printf '\n'
export AM_MCP_TOKEN
export AM_MCP_URL=http://127.0.0.1:8615/mcp
python3 examples/mcp_motion.py
```

The default check reads server capabilities and tool schemas without opening or changing a project. This version has 50 tools. The optional demo opens a **new** four-second project called **Hit Stop · Motion Study**, builds editable type and shapes, validates and applies 11 animation tracks, saves it, and writes eight numbered PNG previews into a new local folder. It doesn't read your gallery or export video. Let the script finish before switching projects.

```bash
python3 examples/mcp_motion.py --demo
```

## 3. Install the complete editing package

Codex and Gemini CLI share the user directory `~/.agents/skills`. Use the [Codex](https://developers.openai.com/codex/skills/) and [Gemini CLI](https://geminicli.com/docs/cli/using-agent-skills/) documentation to check discovery. Other clients may require you to open the package manually. The package supplies editing instructions, local Python helpers, nine presets and anonymous project studies. The MCP connection is still required for live changes.

With Python and curl installed in Termux, download the [installer](../skills/install.py). Review it before running.

```bash
curl -fL https://raw.githubusercontent.com/KaKE-567/AbsentMotionMCP/mcp-server/skills/install.py -o "$HOME/install-absentmotion.py" &&
python3 "$HOME/install-absentmotion.py" &&
python3 "$HOME/.agents/skills/absentmotion-mcp/scripts/selftest.py"
```

Alternatively, run `python3 skills/install.py` from the repository or `python3 AbsentMotion-MCP-Skill-v8.0-preview.2.zip` from the folder containing the offline archive. Choose one method. The installer backs up an existing package outside the discovery directory and preserves the editing lessons and private Claude notes in the same installation. Custom changes to other files remain in the backup. The standalone guide remains available for older clients.

Restart the client and look for `absentmotion-mcp`. In Gemini CLI check `/skills list`. Open the [local example](../skills/absentmotion-mcp/references/scripts.md) for a dry run. Each model still needs a client that can call the server and pass through images to inspect previews. Never put the server token into the package.

## 4. Connect your client

Launch your client from the shell with `AM_MCP_TOKEN` exported. If connecting over Wi-Fi or using a custom port, change the URL in the client settings as well. Merge the entry into any existing config. Keep the rest of your settings.

### Codex

Add the server to `~/.codex/config.toml`. See [Codex MCP settings](https://developers.openai.com/codex/mcp/) and [skill locations](https://developers.openai.com/codex/skills/).

```toml
[mcp_servers.absentmotion]
url = "http://127.0.0.1:8615/mcp"
bearer_token_env_var = "AM_MCP_TOKEN"
tool_timeout_sec = 180
```

### Gemini CLI

Merge the entry into `~/.gemini/settings.json`. Keep the token reference literal and launch Gemini CLI from the shell where you exported it. See [HTTP server settings](https://geminicli.com/docs/tools/mcp-server/) and [environment variables](https://geminicli.com/docs/reference/configuration/).

```json
{
  "mcpServers": {
    "absentmotion": {
      "httpUrl": "http://127.0.0.1:8615/mcp",
      "headers": {"Authorization": "Bearer ${AM_MCP_TOKEN}"},
      "timeout": 180000
    }
  }
}
```

### Claude Code

Add this entry to your project's `.mcp.json`. Leave the environment reference literal so Claude Code can expand it on startup. See [Claude Code MCP settings](https://code.claude.com/docs/en/mcp) and [skill locations](https://code.claude.com/docs/en/skills).

```json
{
  "mcpServers": {
    "absentmotion": {
      "type": "http",
      "url": "http://127.0.0.1:8615/mcp",
      "headers": {"Authorization": "Bearer ${AM_MCP_TOKEN}"}
    }
  }
}
```

```bash
python3 "$HOME/install-absentmotion.py" --claude
```

Restart the client to refresh the tool list. Approve the project server in Claude Code if prompted. Refresh the guide after updating the app. When finished, close the client and run `unset AM_MCP_TOKEN` in the shell.

## 5. Try a specific edit

Open the demo and ask the client to refine its timing.

> Use AbsentMotion MCP. In the open Hit Stop project, inspect layers and compare frames 29, 30, 33, 41 and 52. Keep the white impact at frame 30. Give the dot a shorter second bounce without moving the type or changing the first bounce. Use a merged batch, check the result in rendered frames and save. Leave export to me.

For footage, substitute the actual filenames.

> Make a new vertical project using fight.mp4 and drums.wav. Inspect the footage before cutting. Find the strongest contact pose and align it to the first major bass hit. Let the anticipation breathe. Use a speed ramp that preserves the cut and a short camera recoil. Keep the next cut clean. Show the frame before contact, contact and recovery. Save the editable project.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| Connection refused | Confirm the app is still open, the server shows a running status and the port matches. Use the LAN address only from another device. |
| HTTP 401 | Check the current token and restart the client from the shell that exported it. |
| Missing schemas or tools | Check that the APK came from this branch and refresh the client session. |
| No gallery entries | Check the app's media permissions, then narrow the search by name or media kind. |
| A render or export times out | Inspect the open project and gallery before retrying a write. A client timeout does not cancel the running edit. |
| Previews return but the model cannot see them | Use a client and model with image input, or inspect the saved PNGs. Text-only inspection cannot confirm framing. |

## Development checks

The compile workflow runs Android and desktop compilation, static checks and the MCP tests. To run the focused JVM tests in a configured [build environment](BUILD.md), use the following command.

```bash
./gradlew :app:testCompatDebugUnitTest --tests 'app.absentmotion.mcp.*'
```
