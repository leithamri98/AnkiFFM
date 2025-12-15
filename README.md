# Anki Overdrive Steuerung über Java

Dieses Projekt implementiert ein Java-API zur Steuerung von Anki-Overdrive-Autos über Bluetooth unter Linux (BlueZ).
Die Anbindung an BlueZ erfolgt über die externe Bibliothek **BluezInC** und eine dazugehörige native Shared Library
(**libanki.so**), die per **Java Foreign Function & Memory API (FFM)** aus Java heraus aufgerufen wird.

---------------------------------------------------

## ✨ Features

- Initialisierung via `anki_init()`
- Scannen via `anki_scan_and_print()`
- Verbinden via `anki_connect()` und Stabilisierung via `anki_wait_for_connection()`
- SDK-Modus aktivieren
- Geschwindigkeit setzen via `anki_set_speed()`
- Event-Loop während der Fahrt via `anki_pump_events()`
- Java-API: `AnkiAdapter`, `AnkiCar`, `AnkiCarId`, `AnkiCars`, `AnkiException`

Beispiel → **DriveCarExample** steuert dein Auto komplett aus Java heraus.

---------------------------------------------

# 📦 Projektstruktur

- `anki-core/` – API + native Implementierung (Adapter/Car) + FFM-Bindings (`BluezIncNative`)
- `anki-examples/` – Beispiele (z.B. `DriveCarExample`)

-------------------------------------------------

🔧 Voraussetzungen

- Linux mit BlueZ (z.B. Fedora)
- Java 22+ (kompatible Version mit FFM)
- Maven
- Bluetooth-Adapter
- Bluetooth-Adapter + eingeschaltetes Anki-Overdrive-Auto in Reichweite

------------------------------------------------

## Native Library (`libanki.so`) bereitstellen

Dieses Maven-Projekt enthält **keinen C-Code**. Es erwartet lediglich, dass eine
passende `libanki.so` im System verfügbar ist.

Empfohlener Nutzer-Installationsort:

mkdir -p ~/.local/lib
# libanki.so hierher kopieren:
cp /pfad/zur/libanki.so ~/.local/lib/

sicherstellen, dass der Loader die Library findet:
export LD_LIBRARY_PATH="$HOME/.local/lib:${LD_LIBRARY_PATH}"

BUILD :
mvn clean install

------------------------------------------------

🏁 Beispiele ausführen

🚗 1. Auto fahren: DriveCarExample

mvn -pl anki-examples exec:java \
  -Dexec.mainClass=de.ostfalia.ba.anki.examples.DriveCarExample

🔍 2. Autos scannen: ScanCarsExample
Listet alle Bluetooth-Geräte, markiert echte Anki-Autos.

🔌 3. Einfaches Verbindungsbeispiel: SimpleConnectionExample
Verbindet sich nur mit einem Auto, ohne es zu steuern.

📈 4. Geschwindigkeit hochfahren: SpeedRampExample
Erhöht die Geschwindigkeit schrittweise .

-------------------------------------------------------

🧩 Architekturüberblick
Java-Schichten

API-Schicht
(AnkiAdapter, AnkiCar, AnkiCarId, AnkiException)

Native Implementierung
(NativeAnkiAdapter, NativeAnkiCar)
→ nutzt FFM, ruft Funktionen aus libanki.so auf.

FFM-Bindings
(BluezIncNative)
→ MethodHandles für alle notwendigen nativen Funktionen.






