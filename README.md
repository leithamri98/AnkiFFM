# JAnki-FFM

A Java library for Bluetooth Low Energy (BLE) communication under Linux,
using the Java Foreign Function & Memory API (FFM).
Evaluated using Anki Overdrive vehicles as a real-world BLE demonstration system.

## Project Goal

The goal of this project is to compensate Java’s missing native Bluetooth API by using:

- Java Foreign Function & Memory API (FFM)
- BluezInC (https://github.com/weliem/bluez_inc)

The API is designed in an object-oriented way and clearly separates:

- public API
- Intrnal FFM/native bindings
- test and evaluation code

## Project Structure

    janki-core/
     ├─ janki.api        // public object-oriented API (Auto, Adapter, Device, ...)
     ├─ janki.internal   // FFM + BluezInC bindings 

    janki-test/
     └─ janki.test       // Test programs 

## Prerequisites

### Operating System

- Linux (BlueZ required)

### Java

- Java 23 or higher (FFM API stable since Java 22)
- Tested with Java 25

The JVM must be started with:

    --enable-native-access=ALL-UNNAMED

### Native Libraries

This project uses BluezInC, which depends on BlueZ and GLib.

The following system libraries must be available on the system (usually installed via the package manager):

BlueZ
GLib / GIO


## Building the Project

The project uses Maven.

To build and install all modules, run:

```
 mvn clean install
```

## Running the Examples

### Scan for Bluetooth Devices
```
    java --enable-native-access=ALL-UNNAMED -cp target/test-classes:target/classes de.janki.demo.ScanTest
```


This program scans for nearby Bluetooth devices and prints their addresses and names.


### Drive an Anki Overdrive Car / Recieve Informations

```
   java --enable-native-access=ALL-UNNAMED   -cp target/test-classes:target/classes   de.janki.demo.CarControlTest C8:84:C9:33:62:0C <MAC>
```

Example:

    janki.test.CarControlTest C8:84:C9:33:62:0C


## Academic Context

This project was developed as part of a Bachelor’s thesis.
Its purpose is to evaluate Java’s Foreign Function & Memory API for Bluetooth device integration.

> *Verwendung von Bluetooth-Geräten mit Javas Foreign Function & Memory API*

- **Author:** Leith Amri
- **First examiner:** Prof. Dr. Bernd Müller
- **Second examiner:** M. Sc. Falk Morgenstern
- **Submission:** March 2026