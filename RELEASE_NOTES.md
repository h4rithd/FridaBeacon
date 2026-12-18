# FridaBeacon 1.2 - Install-time TLS override

For networks that intercept TLS with a CA the device does not have (corporate SSL inspection, a different Burp CA), v1.1 still stopped the install. v1.2 lets you finish it.

## What changed

- When the certificate is rejected, the installer prints the certificate issuer it received and asks:
  - **Volume Up**: continue without TLS verification, for this install only.
  - **Volume Down**, or no answer within 20 seconds: abort.
  On an emulator, use the volume buttons on its side toolbar.
- Downloads use Android's global HTTP proxy (`adb shell settings put global http_proxy HOST:PORT`) when one is set, and connect directly if it is unreachable.
- Still included from v1.1: trust for system, APEX, user-installed and Magisk-module CAs.

## Install

1. Download `FridaBeacon-v1.2.zip` from the release assets below.
2. In Magisk, open **Modules -> Install from storage** and select the ZIP. Keep the device connected to the internet during installation.
3. Reboot Android. The module card shows 🟢 when its Frida server is running.

Upgrading: install the v1.2 ZIP over the existing module and reboot.

The ZIP contains FridaBeacon code only. It downloads the official Frida server from GitHub during installation. See the [README](https://github.com/h4rithd/FridaBeacon#readme) for controls and troubleshooting.
