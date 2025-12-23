package de.janki.api;

import de.janki.internal.BincScanFfm;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Represents a Bluetooth adapter (controller).
 * It provides discovery (scan) and device lookup by address
 */
public final class Adapter {

  private final String name;

  //constructor
  Adapter(String name) { 
    this.name = name;
  }

  //returns the adapter name 
  public String getName() {
    return name;
  }

  // Returns the default adapter instance. (in tis project we are using system s defalut BlueZ adapter)
  public static Adapter defaultAdapter() {
    return new Adapter("default");
  }

  //creates a device handle for a known MAC address.
  //this does not connect automatically.
  public Device getDevice(String macAddress) {
    Objects.requireNonNull(macAddress, "macAddress");
    return new Device(macAddress);
  }

  // Scans for nearby devices for the given duration.
  public void scan(long durationMs, Consumer<Device> onDevice) {
    Set<String> seenAddresses = new HashSet<>();

    BincScanFfm.scan(durationMs, (address, name) -> {
      if (address == null) return;

      //each device only one, no duplications
      if (!seenAddresses.add(address)) return;

      Device device = new Device(address, name);
      onDevice.accept(device);
    });
  }
}