# JAnki-FFM

A simple Java library to use Bluetooth devices via the Java Foreign Function & Memory API (FFM).
The library is evaluated using Anki Overdrive as an example device.

## Getting Started

The class "janki.api.Auto" is the public API for controlling an Anki Overdrive car .

For simple testing without writing your own code, have a look at:

    janki.test.DriveTest
    janki.test.ScanTest

These classes are small CLI programs used to demonstrate and evaluate the API.

## Project Goal

The goal of this project is to compensate Java’s missing native Bluetooth API by using:

- Java Foreign Function & Memory API (FFM)
- BluezInC (https://github.com/weliem/bluez_inc)

The API is designed in an object-oriented way and clearly separates:

- public API
- native bindings
- test and evaluation code

## Project Structure

    janki-core/
     ├─ janki.api        // public object-oriented API (Auto, Adapter, Device)
     ├─ janki.internal   // FFM + BluezInC bindings 

    janki-test/
     └─ janki.test       // Test programs (ScanTest, DriveTest)

## Prerequisites

### Operating System

- Linux (BlueZ required)

### Java

- Java LTS with Foreign Function & Memory API support
- Tested with Java 25

The JVM must be started with:

    --enable-native-access=ALL-UNNAMED

### Native Libraries

This project uses BluezInC, which depends on BlueZ and GLib.

The following native libraries must be installed and available to the system linker:

- libBinc.so
- libgio-2.0.so
- libglib-2.0.so

Check installation with:

    ldconfig -p | grep -i binc
    ldconfig -p | grep -i gio

If required, update the linker cache:

    sudo ldconfig

## Building the Project

The project uses Maven.

To build and install all modules, run:

```
 mvn clean install
```

## Running the Examples

### Scan for Bluetooth Devices
```
    java --enable-native-access=ALL-UNNAMED \
      -cp janki-core/target/janki-core-1.0.0-SNAPSHOT.jar:janki-test/target/janki-test-1.0.0-SNAPSHOT.jar \
      janki.test.ScanTest
```


This program scans for nearby Bluetooth devices and prints their addresses and names.


### Drive an Anki Overdrive Car / Recieve Informations

```
    java --enable-native-access=ALL-UNNAMED \
      -cp janki-core/target/janki-core-1.0.0-SNAPSHOT.jar:janki-test/target/janki-test-1.0.0-SNAPSHOT.jar \
      janki.test.CarControlTest <MAC>
```

Example:

    janki.test.CarControlTest C8:84:C9:33:62:0C


## Academic Context

This project was developed as part of a Bachelor’s thesis.
Its purpose is to evaluate Java’s Foreign Function & Memory API for Bluetooth device integration.