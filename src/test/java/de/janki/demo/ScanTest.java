package de.janki.demo;

import de.janki.api.Adapter;
import de.janki.api.Device;
import de.janki.api.BluetoothNative;

/**
 * Simple test program used to evaluate Bluetooth device discovery
 * via the BluezInC library and Java FFM.
 *
 * Ablauf:
 * scan for 5 seconds
 * print discovered devices
 */
public final class ScanTest {

  public static void main(String[] args) {
    System.out.println("=== ScanTest (5s) ===");

    //initializes bluetooth/BlueZ infrastructure
    BluetoothNative.init();

    //obtains the system s default bluetooth adapter
    Adapter adapter = Adapter.defaultAdapter();

    //starts a scan for nearby bluetooth devices (5 seconds)
    adapter.scan(5000, (Device d) -> {
      
      // print device adress and name if available
      System.out.println(d.getAddress() + " " + (d.hasName() ? d.getName() : "(no name)"));
    });

    System.out.println("=== done ===");
  }
}