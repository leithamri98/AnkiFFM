package de.janki.api;

import de.janki.internal.BluetoothScannerFfm;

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

  /**
   * Creates an adapter with the given internal name
   * 
   * @param name the internal name of the adapter
   */
  Adapter(String name) { 
    this.name = name;
  }

  /**
   * Return the internal name of this adapter
   * 
   * @return the adapter name
   */
  public String getName() {
    return name;
  }

  /**
   * Returns the default system Bluetooth adapter.
   * 
   * @return the default adapter instance
   */
  public static Adapter defaultAdapter() {
    return new Adapter("default");
  }

  /**
   * Creates a device handle for a known Bluetooth MAC address
   * 
   * @param macAddress the bluetooth MAC address of the target device
   * @return a Device instance for the given address
   * @throws NullPointerException if macAddress is null
   */
  public Device getDevice(String macAddress) {
    Objects.requireNonNull(macAddress, "macAddress");
    return new Device(macAddress);
  }

  /**
   * Scans for nearby devices for the given duration
   * 
   * @param durationMs the scan duration in milliseconds
   * @param onDevice callback invoked for each newly discovered Device
   */
  public void scan(long durationMs, Consumer<Device> onDevice) {
    Set<String> seenAddresses = new HashSet<>();

    BluetoothScannerFfm.scan(durationMs, (address, name) -> {
      if (address == null) return;

      //each device only one, no duplications
      if (!seenAddresses.add(address)) return;

      Device device = new Device(address, name);
      onDevice.accept(device);
    });
  }
}