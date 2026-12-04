#!/bin/sh
# Compila y ejecuta las pruebas de logica del firmware avanzado y del firmware cruceta en la PC.
set -e
cd "$(dirname "$0")"
g++ -std=c++17 -Istub_include -Wall -Wno-unused-function -include arduino_stub.h -x c++ test_firmware.cpp -o /tmp/test_firmware_rcdc
/tmp/test_firmware_rcdc
# Firmware cruceta
g++ -std=c++17 -Istub_include -Wall -Wno-unused-function -Wno-misleading-indentation -include arduino_stub.h -x c++ test_cruceta.cpp -o /tmp/test_cruceta_rcdc
/tmp/test_cruceta_rcdc
