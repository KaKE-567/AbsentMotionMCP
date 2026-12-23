# Antigravity Remote to AbsentMotion on Android

## Android Cloud Mode without Termux

In the ARM64 test APK open Settings → Advanced → Cloud Mode. Leave local MCP off unless you also need LAN access. Choose the level of access below. Tap Start Cloud Mode and wait for the hostname. The separate key belongs in a project network secret as described in step 2 under Connect the cloud session. Never share the key in chat. The selected tunnel provider terminates HTTPS and can see the temporary key, project responses and previews. Use a non-sensitive copy.

For an independent route, select **Use localhost.run instead of Cloudflare** before starting. The APK opens an outbound SSH connection on port 22. Use only the exact new hostname shown by the app in Antigravity. Refresh `examples/cloud.py` from `mcp-server` before connecting because older copies only recognize Cloudflare. Free relays can be throttled. If your network blocks SSH, stop the session and use another network. No Termux process is needed.

- **Full Control** grants every registered MCP tool across projects for this session. This includes project creation and switching, available device media, previews, editing, saving, layer deletion, media removal and export. Anyone holding the hostname and key gets that access. Enable this only for a trusted agent. The option resets after starting and the notification identifies an active Full Control session.
- **Single project** is the default. Leave Full Control off and enable individual editing and preview permissions as needed. The first project inspected with `project_info` is pinned until you stop the session.

Use the two copy buttons for the hostname and key. Copying the key replaces the clipboard contents. In single-project mode open the intended project before asking the agent to call `project_info`. In Full Control use the switching instructions below. Use the remote commands below with the copied hostname. Skip all phone shell instructions. Stop from the notification or Cloud Mode screen, then delete the secret. Each start requires a new hostname and key. Keep AbsentMotion running. Cloud Mode has no session timer. Startup allows two attempts of up to 75 seconds each. Stop the session after use, especially if the key was shared. Calls already dispatched may finish.

The test build compiles cloudflared 2026.12.2 for Android using Go 1.27.5 and the NDK. The ARM64 compatDebug build needs -PamTest=true and ANDROID_NDK on Linux x86_64. The helper and notices are packaged in the APK. Quick Tunnels are experimental.

### Transfer assets from the cloud

The MCP build with asset_upload can stage images, sounds and fonts directly in Full Control. The project-scoped mode does not grant these capabilities. [Transfer commands and preset catalogue](../skills/absentmotion-mcp/references/cloud-library.md). A tool list without asset_upload means the session needs a newer app or a different permission level. Never copy tokens into a command.

### Switch projects in Full Control

Use the same hostname and secret throughout the session. Refresh the tool list. Run these commands from the cloud checkout with HOST replaced by the hostname. Pick the requested project by its exact ID from the list. If the title matches several projects, resolve the ambiguity before opening one. Save pending edits before switching.

```sh
python3 examples/cloud.py remote HOST list
python3 examples/cloud.py remote HOST projects_list
python3 examples/cloud.py remote HOST project_open '{"id":"REPLACE_WITH_PROJECT_ID"}'
python3 examples/cloud.py remote HOST project_info
```

Skip project_open if already on target. Confirm the returned ID before editing, then refresh layers_list and discard layer IDs from the previous project. If opening times out, check project_info again before attempting more changes. Manually switching projects on the phone also works. Avoid switching while the agent is writing.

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

Full Control includes edits and previews. For single-project Cloud Mode edits, enable Allow edits and saving before starting. To add preview access, enable Allow frame previews. If already connected, stop and start a fresh session. For the alternative Termux bridge only, restart on the phone with `python "$HOME/am-cloud.py" phone --edit --preview` and configure the new host and temporary secret. Edit mode allows changing and saving whichever project is currently open. Preview mode allows sending rendered frames to the remote agent. The Termux bridge and single-project mode exclude gallery browsing, remote project switching, layer deletion and export. Use `python3 examples/cloud.py remote HOST TOOL 'JSON_OBJECT'` for individual calls. For example, `python3 examples/cloud.py remote HOST layers_list '{}'`. Ask the agent to read skills/absentmotion-mcp/SKILL.md, use only listed tools and check the project ID before changes.

## Stop and diagnose

Tap Stop Cloud Mode from the app or notification. For the alternative bridge, press Ctrl+C in Termux and turn off local MCP. Delete the network secret in Antigravity. Only the separate Termux bridge expires after 30 minutes. Leaving AbsentMotion running is necessary. Turning the LAN server on or off or restarting the app ends an active cloud session. A request already forwarded to the editor can complete. Network failure or Android shutting down the service can still interrupt live access. Save at milestones during long edits.

- An initial local connection failure means the port, token or running editor needs checking.
- Cloud HTTP 401 means the bridge did not receive its expected temporary bearer. Verify the exact host and project, then start a fresh run. Do not paste credentials into chat.
- A cloud permission error or a missing tool requires checking your selected permissions. Check for `projects_list` in Full Control. In single-project mode run `project_info` first with the project open on the phone.
- HTTP 400 can mean an excluded tool or changed local credentials. HTTP 502 can mean the phone app stopped. Recheck state before retrying a timed-out edit.
- If Quick Tunnel or the cloud network is blocked, use [Remote Control](https://antigravity.google/docs/remote-control/) with a working local agy CLI via `agy --remote-control` and select that host in Devices. That runs tools locally. See [Remote Agents](https://antigravity.google/docs/remote-agents/) for environment settings.
