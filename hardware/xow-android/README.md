# Xbox Wireless Adapter preview

This ARM64 preview runs the upstream Xbox Wireless protocol from [xow](https://github.com/medusalix/xow) as a separate executable. Android grants the USB connection, and the Hub uses its Shizuku bridge to create Android gamepads. The driver is intended for Microsoft USB hardware IDs `045e:02e6`, `045e:02fe` and `045e:091e`. Rumble and headset audio are outside this preview.

1. Download and extract Microsoft's original adapter firmware. In Windows, download [the official driver CAB](https://catalog.s.download.windowsupdate.com/c/msdownload/update/driver/drvs/2017/07/1cd6a87c-623f-4407-a52d-c31be49e925c_e19f60808bdcbfbd3c3df6be3e71ffc52e43261e.cab), save it as `driver.cab`, and run `expand.exe -F:FW_ACC_00U.bin driver.cab .` from its folder. On Linux or WSL with `curl` and `cabextract`, run `bash hardware/xow-android/get-firmware.sh`. An existing xow installation's `xow_dongle.bin` with the same SHA-256 also works. The APK does not contain Microsoft firmware.
2. Copy the file to the tablet, start Shizuku, and plug in the adapter.
3. In **Settings → Controllers → Connected devices**, import the firmware in **Xbox Wireless driver (preview)**. Choose **Start**, grant Android USB access, then choose **Pair** and press Pair on the controller. **Stop** closes the driver and its virtual gamepads.

The separately executed driver is GPL-2.0-or-later. Its corresponding source consists of the files in this directory and upstream xow at commit `d335d6024f8380f52767a7de67727d9b2f867871`. The build script fetches that exact revision and applies the Android USB and input adaptations. The Hub passes the user-authorized USB file descriptor and exchanges fixed-size gamepad reports over a same-UID local socket. See [COPYING](COPYING).
