package janki.test;

import janki.api.Adapter;
import janki.api.Device;
import janki.api.BluetoothNative;

/**
 * Simple test program used to evaluate Bluetooth device discovery
 * via the BluezInC library and Java FFM.
 *
 * Ablauf:
 * - scan for 5 seconds
 * - print discovered devices
 */
public final class ScanTest {

  public static void main(String[] args) {
    System.out.println("=== ScanTest (5s) ===");

    BluetoothNative.init();

    Adapter adapter = Adapter.defaultAdapter();

    adapter.scan(5000, (Device d) -> {
      System.out.println(d.getAddress() + " " + (d.hasName() ? d.getName() : "(no name)"));
    });

    System.out.println("=== done ===");
  }
}