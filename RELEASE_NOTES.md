# FridaBeacon 1.1 - Proxy CA support

Fixes Frida downloads failing with `Trust anchor for certification path not found` when the device's traffic is intercepted by Burp Suite, mitmproxy or another proxy with its own CA.

## What changed

- The downloader trusts every CA installed on the device: system and APEX stores, user-installed CAs, and CAs shipped by enabled Magisk modules (for example a Burp certificate module).
- If the proxy CA cannot be installed, create `/data/adb/fridabeacon-insecure-tls` to skip TLS verification for FridaBeacon downloads, then delete it afterwards.
- Clearer error messages when a TLS certificate is rejected.

## Install

1. Download `FridaBeacon-v1.1.zip` from the release assets below.
2. In Magisk, open **Modules -> Install from storage** and select the ZIP. Keep the device connected to the internet during installation.
3. Reboot Android. The module card shows 🟢 when its Frida server is running.

Upgrading from v1.0: install the v1.1 ZIP over the existing module and reboot.

The ZIP contains FridaBeacon code only. It downloads the official Frida server directly from GitHub during installation. See the [README](https://github.com/h4rithd/FridaBeacon#readme) for controls and troubleshooting.
