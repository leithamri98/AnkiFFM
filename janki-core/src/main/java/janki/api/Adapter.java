package janki.api;

import janki.internal.BincScanFfm;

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

  Adapter(String name) { 
    this.name = name;
  }

  //returns the adapter name 
  public String getName() {
    return name;
  }

   // Returns the default adapter instance.
  //Note: In this project we use the system's default BlueZ adapter
   
  public static Adapter defaultAdapter() {
    return new Adapter("default");
  }

  //creates a Device handle for a known MAC address.
  //This does not connect automatically.</p>
  public Device getDevice(String macAddress) {
    Objects.requireNonNull(macAddress, "macAddress");
    return new Device(macAddress);
  }

  // Scans for nearby devices for the given duration.
  public void scan(long durationMs, Consumer<Device> onDevice) {
    Set<String> seenAddresses = new HashSet<>();

    BincScanFfm.scan(durationMs, (address, name) -> {
      if (address == null) return;

      //jedes Gerät nur einmal
      if (!seenAddresses.add(address)) return;

      Device device = new Device(address, name);
      onDevice.accept(device);
    });
  }
}