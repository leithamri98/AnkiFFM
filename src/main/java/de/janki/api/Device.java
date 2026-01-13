package de.janki.api;

import de.janki.internal.BincOverdriveFfm;

/**
 * Represents a Bluetooth device (identified by its MAC address).
 *
 * Provides basic connection management.
 * Low-level Bluetooth / native details are handled internally.
 */
public class Device {

  private final String address;
  private final String name;
  private volatile boolean connected;

  Device(String address) { 
    this(address,null);
  }

   Device(String address, String name) { 
    this.address = address.trim();
    this.name = (name == null || name.isBlank()) ? null : name.trim();
  }

  /** Returns the device MAC address */
  public String getAddress() {
    return address;
  }

    /** Returns the device name if known */
  public String getName() {
    return name;
  }

  /** True if a name is known for this device. */
  public boolean hasName() {
    return name != null;
  }

  //connects the device and waits until bluetooth services are resolved
  //this method blocks until the car is ready or a timeout occurs 
  public void connect(long timeoutMs) {
    BincOverdriveFfm.connectBlocking(address, timeoutMs);
    connected = true;
  }

  // connect with a default timeout (8 seconds).
  public void connect() {
     BincOverdriveFfm.connectBlocking(address, 15000);
  }

  //disconnects from the device 
  public void disconnect() {
    BincOverdriveFfm.disconnect();
    connected = false;
  }

  // Returns true if connect() was called successfully
  public boolean isConnected() {
    return connected;
  }
}