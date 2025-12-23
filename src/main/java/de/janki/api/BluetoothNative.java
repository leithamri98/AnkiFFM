package de.janki.api;

import de.janki.internal.NativeLibraries;

public final class BluetoothNative {
  private BluetoothNative() {}

  // Loads native library BlueZinC. Called at program start before using the car
  public static void init() {
    NativeLibraries.loadBluezInc();
  }
}