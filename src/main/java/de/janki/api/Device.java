package de.janki.api;

import de.janki.internal.OverdriveConnectionFfm;

/**
 * Represents a Bluetooth device (identified by its MAC address).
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


  /**
   * Creates a device with a MAC adress and a display name
   * 
   * @param address the bluetooth MAC adress of the device
   * @param name the human-readable name of the device. or null if unknown
   */
  Device(String address, String name) { 
    this.address = address.trim();
    this.name = (name == null || name.isBlank()) ? null : name.trim();
  }

  /** Returns the bluetooth MAC address of the device
   * 
   * @return  the MAC adress as a string
   */
  public String getAddress() {
    return address;
  }

    /** 
     * Returns the display name of the device, if known.
     * 
     * @return the device name name or null if no name is available
    */
  public String getName() {
    return name;
  }

  /** 
   * True if a display name is known for this device.
   * 
   * @return true if the device name is available, false otherwise  
  */
  public boolean hasName() {
    return name != null;
  }

  /** connects the device and waits until bluetooth services are resolved
    *   this method blocks until the car is ready or a timeout occurs 
    * 
    * @param timeoutMs maximum time to wait for the connection in milliseconds
  */
  public void connect(long timeoutMs) {
    OverdriveConnectionFfm.connectBlocking(address, timeoutMs);
    connected = true;
  }

  /** 
   * connect with a default timeout (15 seconds) 
  */ 
  public void connect() {
     OverdriveConnectionFfm.connectBlocking(address, 15000);
  }

  /**
   * disconnects from the device 
  */
  public void disconnect() {
    OverdriveConnectionFfm.disconnect();
    connected = false;
  }

  /** 
   * Returns true if connect() was called successfully
   * 
   * @Return true if connect() was called successfully
  */ 
  public boolean isConnected() {
    return connected;
  }
}