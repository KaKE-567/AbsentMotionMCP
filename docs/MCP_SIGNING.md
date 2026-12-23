# Keeping APK updates installable

The old GitHub Actions debug build used an ephemeral signing key. An APK contains its public certificate. That certificate cannot sign a replacement. Leave the old installation and projects intact. Android checks package identity, signer and version. [Android app signing](https://developer.android.com/studio/publish/app-signing).

The new workflow builds app.absentmotion.mcp alongside the old test app. Each workflow run increments its version code. Inspect package.txt and certificate.txt in the artifact. A preview APK has a temporary key. Installing that preview without re-signing will not establish a stable update chain. Do not uninstall to resolve a certificate mismatch.

## Before the first long-term installation

Use one private signing key for every build. Choose one method and keep a separate secure backup of the key. Never send it to an AI, share it in chat, commit it, publish it as an artifact or store it in a public CI cache.

- Phone signing. Sign the downloaded preview on your device with a trusted APK signing application and your own persistent key before the first install. Re-sign each subsequent preview with the exact same key. Keep the signed copy and compare the signer before each update.
- Repository signing. As repository owner, create a dedicated keystore with alias mcp and matching store and key passwords. Put its single-line base64 encoding in the GitHub Actions repository secret MCP_KEYSTORE_BASE64 and the password in MCP_KEYSTORE_PASSWORD. Protect workflow changes and grant write access only to trusted maintainers. Use a fresh APK workflow dispatch on mcp-server. The resulting AbsentMotion-MCP.apk is re-signed and verified. Ensure subsequent artifacts have the same SHA-256 signer certificate. A preview suffix means the stable key was absent.

For the repository option, in a private environment with JDK keytool, run once and enter a strong password at the prompt.

```sh
umask 077
keytool -genkeypair -storetype PKCS12 -keystore mcp.p12 -alias mcp -keyalg RSA -keysize 3072 -validity 10000
base64 < mcp.p12 | tr -d '\n' > mcp-private-base64.txt
```

The text file contains private signing material. Transfer it only to the secret field and remove the temporary text after configuration. Retain the keystore and password securely. If you already use a stable signer, do not generate a different one.
