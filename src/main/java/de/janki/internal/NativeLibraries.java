package de.janki.internal;

import java.io.*;
import java.nio.file.*;

/**
 * Loads the native libraries required for Bluetooth communication.
 *
 * This project bundles BluezInC inside the JAR/resources,
 * so it can run out-of-the-box after a normal Maven build.
 *
 * System libraries (GLib/GIO) are loaded via the system linker.
 */

public final class NativeLibraries {
  
  private static volatile boolean loaded;

  /** Private consctructor */
  private NativeLibraries() {}

  /**
   * Loads the BluezInC native library and the required GLib system libraries.
   */
  public static void loadBluezInc() {
    if (loaded) return;
    synchronized (NativeLibraries.class) {
      if (loaded) return;

      // bundled BluezInC (libBinc.so) from resources
      loadFromResource("/native/linux-x86_64/libBinc.so", "libBinc.so");

      // system libs (installed via Linux packages)
      try {

        // GLib / GIO are loaded from system paths
        System.loadLibrary("gio-2.0");
        System.loadLibrary("glib-2.0");

      } catch (UnsatisfiedLinkError e) {
        throw new IllegalStateException("Missing system libraries gio-2.0 / glib-2.0. Please install BlueZ + GLib packages. Error: "
                + e.getMessage(), e);
      }

      loaded = true;
    }
  }

  /**
   * Loads a native library that is bundled as a resource inside the project.
   *
   * The temporary file is marked for deletion when the JVM exits.
   *
   * @param resourcePath  path to the native library inside the resources folder
   * @param fileName      name of the temporary native library file
   */
  private static void loadFromResource(String resourcePath, String fileName) {
    try (InputStream in = NativeLibraries.class.getResourceAsStream(resourcePath)) {
      if (in == null) {
        throw new IllegalStateException("Native resource not found: " + resourcePath);
      }
      // Create a temporary file for the native library
      Path tmp = Files.createTempFile("janki-", "-" + fileName);
      tmp.toFile().deleteOnExit();

      // Copy the library from the JAR/resources to the temporary file
      Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
      
      // Load the native library from the temporary file
      System.load(tmp.toAbsolutePath().toString());
      
    } catch (Exception e) {
      throw new IllegalStateException("Failed to load native library from " + resourcePath, e);
    }
  }

}