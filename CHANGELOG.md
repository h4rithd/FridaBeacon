# Changelog

## 1.1 - Proxy CA support

- Fix the Frida download failing with `Trust anchor for certification path not found` on devices whose traffic goes through an intercepting proxy (Burp Suite, mitmproxy) with a custom CA.
- The downloader now trusts CAs from the system and APEX stores, user-installed CAs, and CAs shipped by enabled Magisk modules.
- Optional `/data/adb/fridabeacon-insecure-tls` switch to skip TLS verification when the proxy CA cannot be installed.
- Clearer TLS error messages; redirects are followed with the same trust settings on every hop.

## 1.0 - Initial Release

- Start the official Frida server automatically after Android boots.
- Detect Android ARM, ARM64, x86, or x86_64 and fetch the latest official server during installation.
- Show running state, server version, and localhost port in the module card and status command.
- Use Magisk's Action control to start or stop the server.
- Check and install newer official Frida releases from the module using Android's HTTPS stack and GitHub SHA-256 digests.
