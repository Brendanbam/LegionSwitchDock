# Tablet Dock

Tablet Dock is a standalone Android app for using a compatible tablet with an external display and controller. It never replaces your Android Home screen. When undocked it opens to setup and dock status; the big-screen hub only opens when an independent wired display is detected.

## Compatibility

- Android 13 or newer on a tablet with wired external video support. Having a USB-C port alone does not mean it supports video output.
- Use a compatible USB-C video adapter or dock, and select extended display mode if available. Devices that only mirror the tablet may not support the separate TV hub.
- The existing dock behavior was built on the Lenovo Legion Y700 (2025 / Gen 3). This preview is not yet hardware-tested on other tablets.
- Optional display, charging, and controller extras are device-dependent. Do not grant optional permissions unless you need the associated feature.

## Install the preview

Download the Tablet Dock preview artifact from the workflow on this branch. It installs alongside the existing Obtainium version; it does not update or replace it. Before enabling dock monitoring in the preview, turn off monitoring in the stable app so the two apps don't try to handle the same display connection. The preview starts with background monitoring off.

## Try it

1. Open Tablet Dock while unplugged and confirm only setup appears, with the hub and dimming controls unavailable.
2. Connect a TV or monitor. Confirm the display is detected and open the dock hub manually.
3. Try controller navigation, app launch, and the tablet remote. Then turn on dock monitoring and test auto-launch.
4. Unplug, confirm the TV hub closes, and check that the tablet brightness and controls return to normal.

This is a preview branch, not a Google Play or Obtainium release.
