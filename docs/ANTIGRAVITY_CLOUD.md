# Antigravity Remote to AbsentMotion on Android

## Android Cloud Mode without Termux

In the ARM64 test APK open Settings → Advanced → Cloud Mode. Leave local MCP off unless you also need LAN access. Choose editing and previews only if required. Tap Start Cloud Mode and wait for the hostname. The separate key belongs in a project network secret as described in step 2 under Connect the cloud session. Never share the key in chat. Cloudflare handles project responses and previews. Use a non-sensitive copy.

Use the two copy buttons for the hostname and key. Copying the key replaces the clipboard contents. Open the intended project before asking the agent to call `project_info`. The first successful project selection pins access for this session. Changing projects requires stopping and restarting Cloud Mode. Use the remote commands below with the copied hostname. Skip all phone shell instructions. Stop from the notification or Cloud Mode screen, then delete the secret. Each start requires a new hostname and key. Keep AbsentMotion running. Cloud Mode has no session timer. The 75-second connection timeout only applies during startup. Stop the session after use, especially if the key was shared. Calls already dispatched may finish.

The test build compiles cloudflared 2026.12.2 for Android using Go 1.27.5 and the NDK. The ARM64 compatDebug build needs -PamTest=true and ANDROID_NDK on Linux x86_64. The helper and notices are packaged in the APK. Quick Tunnels are experimental.

## Alternative Termux bridge

This experimental Termux helper lets a Google-hosted agent call MCP over HTTPS using Python shell commands. It does not add a native Marketplace plugin. It requires Python in the remote environment, outbound HTTPS to the temporary host and access to Antigravity network secrets.

## Prepare the phone

Use the [MCP setup](MCP_SETUP.md) to enable the server. Keep AbsentMotion open with a disposable project. Use trusted Wi-Fi or cellular data. The existing app listens on all interfaces. Never forward its port. Android may suspend either app in the background, so keep Termux running, ideally in split screen.

```sh
pkg install python cloudflared curl
curl -fL https://raw.githubusercontent.com/KaKE-567/AbsentMotionMCP/mcp-server/examples/cloud.py -o "$HOME/am-cloud.py"
python "$HOME/am-cloud.py" phone
```

Enter the app token only in the hidden Termux prompt. Add `--port 8615` with your actual port if changed. Review the scope and type START. The program runs a [Cloudflare Quick Tunnel](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/) to a temporary loopback proxy. Cloudflare handles the traffic and the remote agent receives requested results. This is for short test sessions. Do not use sensitive projects. The temporary bearer credential and exact host together grant access. Keep them out of screenshots, chat and commits.

## Connect the cloud session

1. In Antigravity Remote select KaKE-567/AbsentMotionMCP on branch mcp-server. Use a trusted project and Request review permissions.
2. Open [Antigravity on the web](https://antigravity.google.com) with the same account. Use Project Settings → Environment → Add secret. If the controls are missing on mobile, try desktop site in the phone browser. Select a network secret, specify only the exact hostname copied from Cloud Mode or printed by the alternative Termux bridge, and select Bearer authentication. Paste only the temporary value. Avoid wildcard hosts and global scope. Never give the app token to the remote agent.
3. Start a new remote run. Give the agent the text below with HOST replaced by just the temporary hostname. The network proxy supplies authorization to the matching host. The remote command uses the repository copy, not the phone path.

```text
Run python3 examples/cloud.py remote HOST list
Then run python3 examples/cloud.py remote HOST project_info
Report the open project title and size. Stop on any error. Do not change anything or print credentials.
```

For Cloud Mode edits, enable Allow edits and saving before starting. To add preview access, enable Allow frame previews. If already connected, stop and start a fresh session. For the alternative Termux bridge only, restart on the phone with `python "$HOME/am-cloud.py" phone --edit --preview` and configure the new host and temporary secret. Edit mode allows changing and saving whichever project is currently open. Preview mode allows sending rendered frames to the remote agent. Gallery browsing, project switching, layer deletion and export are excluded. Keep the working copy open for the whole session. Use `python3 examples/cloud.py remote HOST TOOL 'JSON_OBJECT'` for individual calls. For example, `python3 examples/cloud.py remote HOST layers_list '{}'`. Ask the agent to read skills/absentmotion-mcp/SKILL.md, use only listed tools and check the project ID before changes.

## Stop and diagnose

Tap Stop Cloud Mode from the app or notification. For the alternative bridge, press Ctrl+C in Termux and turn off local MCP. Delete the network secret in Antigravity. Only the separate Termux bridge expires after 30 minutes. Leaving AbsentMotion running is necessary. Turning the LAN server on or off or restarting the app ends an active cloud session. A request already forwarded to the editor can complete. Network failure or Android shutting down the service can still interrupt live access. Save at milestones during long edits.

- An initial local connection failure means the port, token or running editor needs checking.
- Cloud HTTP 401 means the bridge did not receive its expected temporary bearer. Verify the exact host and project, then start a fresh run. Do not paste credentials into chat.
- A cloud permission error or a missing tool requires checking your selected permissions. Run `project_info` first with the project open on the phone.
- HTTP 400 can mean an excluded tool or changed local credentials. HTTP 502 can mean the phone app stopped. Recheck state before retrying a timed-out edit.
- If Quick Tunnel or the cloud network is blocked, use [Remote Control](https://antigravity.google/docs/remote-control/) with a working local agy CLI via `agy --remote-control` and select that host in Devices. That runs tools locally. See [Remote Agents](https://antigravity.google/docs/remote-agents/) for environment settings.
