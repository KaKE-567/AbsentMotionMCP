# Antigravity Remote to AbsentMotion on Android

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
2. Open [Antigravity on the web](https://antigravity.google.com) with the same account. Use Project Settings → Environment → Add secret. If the controls are missing on mobile, try desktop site in the phone browser. Select a network secret, specify only the exact hostname printed in Termux, and select Bearer authentication. Paste only the temporary value. Avoid wildcard hosts and global scope. Never give the app token to the remote agent.
3. Start a new remote run. Give the agent the text below with HOST replaced by just the temporary hostname. The network proxy supplies authorization to the matching host. The remote command uses the repository copy, not the phone path.

```text
Run python3 examples/cloud.py remote HOST list
Then run python3 examples/cloud.py remote HOST project_info
Report the open project title and size. Stop on any error. Do not change anything or print credentials.
```

For edits restart on the phone with `python "$HOME/am-cloud.py" phone --edit --preview` and configure the new host and temporary secret. Edit mode allows changing and saving whichever project is currently open. Preview mode allows sending rendered frames to the remote agent. Gallery browsing, project switching, layer deletion and export are excluded. Keep the working copy open for the whole session. Use `python3 examples/cloud.py remote HOST TOOL 'JSON_OBJECT'` for individual calls. For example, `python3 examples/cloud.py remote HOST layers_list '{}'`. Ask the agent to read skills/absentmotion-mcp/SKILL.md, use only listed tools and check the project ID before changes.

## Stop and diagnose

Press Ctrl+C in Termux, delete the network secret and turn off MCP in AbsentMotion. The bridge expires after 30 minutes. A request already forwarded to the editor can complete.

- An initial local connection failure means the port, token or running editor needs checking.
- Cloud HTTP 401 means the bridge did not receive its expected temporary bearer. Verify the exact host and project, then start a fresh run. Do not paste credentials into chat.
- HTTP 400 can mean an excluded tool or changed local credentials. HTTP 502 can mean the phone app stopped. Recheck state before retrying a timed-out edit.
- If Quick Tunnel or the cloud network is blocked, use [Remote Control](https://antigravity.google/docs/remote-control/) with a working local agy CLI via `agy --remote-control` and select that host in Devices. That runs tools locally. See [Remote Agents](https://antigravity.google/docs/remote-agents/) for environment settings.
