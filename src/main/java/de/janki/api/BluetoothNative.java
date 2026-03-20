package de.janki.api;

import de.janki.internal.NativeLibraries;

/**
 * Entry point for initialzing the native Bluetooth infrastructure.
 */
public final class BluetoothNative {
  
  /**
   * Private constructor
   */
  private BluetoothNative() {}

  /** 
   * Loads native library BlueZinC. Called at program start before using the car
   * 
   * @throws IllegalStateException if the native library cannot be loaded
   */ 
  public static void init() {
    NativeLibraries.loadBluezInc();
  }
}