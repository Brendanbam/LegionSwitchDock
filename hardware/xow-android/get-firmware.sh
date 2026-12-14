#!/usr/bin/env bash
# Extracts the adapter firmware from Microsoft's published Windows driver CAB.
set -euo pipefail
output="$(realpath -m "${1:-FW_ACC_00U.bin}")"
scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
url=https://catalog.s.download.windowsupdate.com/c/msdownload/update/driver/drvs/2017/07/1cd6a87c-623f-4407-a52d-c31be49e925c_e19f60808bdcbfbd3c3df6be3e71ffc52e43261e.cab
curl --fail --silent --show-error --location "$url" -o "$scratch/driver.cab"
cabextract -q -d "$scratch" -F FW_ACC_00U.bin "$scratch/driver.cab"
(
    cd "$scratch"
    printf '%s  %s\n' 48084d9fa53b9bb04358f3bb127b7495dc8f7bb0b3ca1437bd24ef2b6eabdf66 FW_ACC_00U.bin | sha256sum --check
)
cp "$scratch/FW_ACC_00U.bin" "$output"
printf '%s\n' "$output"
