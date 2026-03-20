package de.janki.internal;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

/**
 *  Bluetooth Low Energy device discovery using BluezInC + Java FFM.
 *
 * This class belongs to the internal/native layer and demonstrates the
 * use of FFM upcalls: BluezInC calls back into Java whenever a device
 * is discovered during scanning.
 */
public final class BluetoothScannerFfm {

  private static final java.lang.foreign.Linker LINKER = BluezInCFfm.LINKER;

// MethodHandles werden erst initialisiert, nachdem die native Library geladen ist.
  private static volatile boolean initialized;

  // Downcalls (initialized after native libraries are loaded)
  private static MethodHandle MH_ADAPTER_GET_DEFAULT;
  private static MethodHandle MH_ADAPTER_FREE;

  private static MethodHandle MH_SET_DISCOVERY_CB;
  private static MethodHandle MH_START_DISCOVERY;
  private static MethodHandle MH_STOP_DISCOVERY;

  private static MethodHandle MH_DEVICE_GET_ADDRESS;
  private static MethodHandle MH_DEVICE_GET_NAME;
  
  private static MethodHandle MH_G_BUS_GET_SYNC;

  private static MethodHandle MH_G_MAIN_LOOP_NEW; 
  private static MethodHandle MH_G_MAIN_LOOP_RUN;
  private static MethodHandle MH_G_MAIN_LOOP_QUIT;

  /** Private constructor */
  private BluetoothScannerFfm() {}

  /**
   * Initializes all required downcalls.
   * Must run only after the native libraries have been loaded.
   */
  private static void initDowncallsIfNeeded() {
    if (initialized) return;
    synchronized (BluetoothScannerFfm.class) {
      if (initialized) return;

      MH_G_BUS_GET_SYNC = BluezInCFfm.downcall("g_bus_get_sync",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_ADAPTER_GET_DEFAULT = BluezInCFfm.downcall("binc_adapter_get_default",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_ADAPTER_FREE = BluezInCFfm.downcall("binc_adapter_free",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_SET_DISCOVERY_CB = BluezInCFfm.downcall("binc_adapter_set_discovery_cb",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_START_DISCOVERY = BluezInCFfm.downcall("binc_adapter_start_discovery",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_STOP_DISCOVERY = BluezInCFfm.downcall("binc_adapter_stop_discovery",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_DEVICE_GET_ADDRESS = BluezInCFfm.downcall("binc_device_get_address",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_DEVICE_GET_NAME = BluezInCFfm.downcall("binc_device_get_name",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_G_MAIN_LOOP_NEW = BluezInCFfm.downcall("g_main_loop_new",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

      MH_G_MAIN_LOOP_RUN = BluezInCFfm.downcall("g_main_loop_run",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_G_MAIN_LOOP_QUIT = BluezInCFfm.downcall("g_main_loop_quit",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      initialized = true;
    }
  }

  /**
   * Converts a native null-terminated UTF-8 C string to a Java String.
   * 
   * @param cStringPtr the native pointer to the C string
   * @return the Java string, or null if the pointer is NULL
   */
  private static String readCStringUtf8(MemorySegment cStringPtr) {
    
    // Return null if the native pointer is NULL
    if (cStringPtr == MemorySegment.NULL) return null;

    // Create a view to avoid reading arbitrary memory
    MemorySegment view = cStringPtr.reinterpret(4096);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);

    // Read bytes until '\0' or the safety limit is reached
    for (long i = 0; i < 4096; i++) {
      
      // Stop at null terminator (end of C string)
      byte b = view.get(ValueLayout.JAVA_BYTE, i);
      if (b == 0) break;
      bytes.write(b);
    }
    // Convert collected UTF-8 bytes to a Java String
    return bytes.toString(StandardCharsets.UTF_8);
  }

/**
   * Listener invoked for each discovered BLE device.
   * Address is always expected; name may be null if not available.
   */
  @FunctionalInterface
  public interface DeviceFoundListener {
    void onDeviceFound(String address, String name);
  }

 /**
   * Runs a discovery scan for the given duration.
   *
   * Requirements:
   * - BlueZ must be running
   * - A Bluetooth adapter must be available
   *
   * @param durationMs scan duration in milliseconds
   * @param listener   callback receiving discovered devices
   */ 
  public static void scan(long durationMs, DeviceFoundListener listener) {

    // Load native libs before resolving symbols via loaderLookup().
    NativeLibraries.loadBluezInc();
    initDowncallsIfNeeded();

    MemorySegment mainLoop = createMainLoop();

    try (Arena arena = Arena.ofShared()) {
        MemorySegment dbusConn = openDBusConnection();
        MemorySegment adapter  = getDefaultAdapter(dbusConn);

        try {
            registerDiscoveryCallback(adapter, listener, arena);
            startDiscovery(adapter);
            scheduleStop(adapter, mainLoop, durationMs);
            runLoop(mainLoop);
        } finally {
            freeAdapter(adapter);
            CallbackState.clear();
        }

    } catch (Throwable t) {
        throw new RuntimeException(t);
    }
  }

  /**
   * Holds the active DeviceFoundListener used by the native discovery callback during a scan.
   */
  private static final class CallbackState {

    // Listener that receives discovered devices
    private static volatile DeviceFoundListener listener;

    // Prevent instantiation
    private CallbackState() {}

    // Register the listener before starting a scan
    static void set(DeviceFoundListener l) {
      listener = l;
    }

    // Clear the listener after the scan finishes
    static void clear() {
      listener = null;
    }

    /**
     * Called from native code (BluezInC) via FFM upcall stub.
     * Signature must match the callback signature expected by BluezInC:
     * void (*cb)(Adapter*, Device*)
     * 
     * @param adapterPtr a native pointer to the bluetooth adapter
     * @param devicePtr a native pointer to the discovered device
     */
    static void onDiscoveryResult(MemorySegment adapterPtr, MemorySegment devicePtr) {
      DeviceFoundListener l = listener;
      if (l == null) return;

      try {
        MemorySegment addrPtr = (MemorySegment) MH_DEVICE_GET_ADDRESS.invokeExact(devicePtr);
        MemorySegment namePtr = (MemorySegment) MH_DEVICE_GET_NAME.invokeExact(devicePtr);

        String address = readCStringUtf8(addrPtr);
        String name = readCStringUtf8(namePtr);

        l.onDeviceFound(address, name);

      } catch (Throwable t) {
        // Im Callback wollen wir NICHT crashen. Wir loggen nur.
        System.err.println("[Callback] error: " + t.getMessage());
      }
    }

    /**
     * Returns a MethodHandle for the onDiscoveryResult(...) callback method.
     * 
     * @return a MethodHandle for onDiscoveryResult
     */
    static MethodHandle discoveryCallbackHandle() {
      try {

        // Returns a MethodHandle for the onDiscoveryResult(...) callback method.
        return java.lang.invoke.MethodHandles.lookup().findStatic(
            CallbackState.class,
            "onDiscoveryResult",
            java.lang.invoke.MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class)
        );
      } catch (NoSuchMethodException | IllegalAccessException e) {
         // Fail if the callback method cannot be resolved
        throw new RuntimeException("Cannot lookup callback method", e);
      }
    }
  }

// ------------------------------------------------------
// ------------------- Helper methods--------------------
// -------------------------------------------------------

  /**
   * Creates a new Glib main loop instance.
   * 
   * @return a native pointer to the GLib main Loop
   */
  private static MemorySegment createMainLoop() {
      try {
          return (MemorySegment) MH_G_MAIN_LOOP_NEW.invokeExact(
              MemorySegment.NULL, 0);
      } catch (Throwable t) {
          throw new RuntimeException("g_main_loop_new failed", t);
      }
  }

  /**
   * Opens a connection to the system D-Bus.
   * 
   * @return a native pointer to the D-Bus connection
   */
  private static MemorySegment openDBusConnection() {
      try {
          MemorySegment conn = (MemorySegment) MH_G_BUS_GET_SYNC.invokeExact(
              BluezInCFfm.G_BUS_TYPE_SYSTEM,
              MemorySegment.NULL,
              MemorySegment.NULL);
          if (conn == MemorySegment.NULL)
              throw new IllegalStateException(
                  "DBus connection is NULL (is BlueZ running?)");
          return conn;
      } catch (Throwable t) {
          throw new RuntimeException("g_bus_get_sync failed", t);
      }
  }

  /**
   * Retrieves the default Bluetooth adapter from BluezInC.
   * 
   * @param dbusConn a native pointer to the D-Bus connection
   * @return a native pointer to the default Bluetooth adapter
   */
  private static MemorySegment getDefaultAdapter(MemorySegment dbusConn) {
      try {
          MemorySegment adapter = (MemorySegment) 
              MH_ADAPTER_GET_DEFAULT.invokeExact(dbusConn);
          if (adapter == MemorySegment.NULL)
              throw new IllegalStateException(
                  "Adapter is NULL (no hci device?)");
          return adapter;
      } catch (Throwable t) {
          throw new RuntimeException("binc_adapter_get_default failed", t);
      }
  }

  /**
   * Regsiters the discovery callback with the Bluetooth adapter.
   * 
   * @param adapter a native pointer to the Bluetooth adapter
   * @param listener the Java listener to receive discovered devices
   * @param arena the memory arena owning the upcall stub lifetime
   * @throws Throwable if the native call fails
   */
  private static void registerDiscoveryCallback(MemorySegment adapter, DeviceFoundListener listener, Arena arena) throws Throwable {

      FunctionDescriptor cbDesc = FunctionDescriptor.ofVoid(
          ValueLayout.ADDRESS,
          ValueLayout.ADDRESS
      );
      CallbackState.set(listener);
      MemorySegment cbStub = LINKER.upcallStub(
          CallbackState.discoveryCallbackHandle(), cbDesc, arena);
      MH_SET_DISCOVERY_CB.invokeExact(adapter, cbStub);
  }

  /**
   * Starts BLE device discovery on the given adapter.
   * 
   * @param adapter a native pointer to the Bluetooth adapter
   * @throws Throwable if the native call fails
   */
  private static void startDiscovery(MemorySegment adapter) throws Throwable {
      MH_START_DISCOVERY.invokeExact(adapter);
  }

  /**
   * Schedules a stopper thread that stops discovery and quits the GLib
   * main loop after the specified duration.
   * 
   * @param adapter a native pointer to the Bluetooth adapter
   * @param mainLoop a native pointer to the GLib main loop
   * @param durationMs the scan duration in milliseconds
   */
  private static void scheduleStop(MemorySegment adapter, MemorySegment mainLoop, long durationMs) {

      Thread stopper = new Thread(() -> {
          try {
              Thread.sleep(durationMs);
              try { MH_STOP_DISCOVERY.invokeExact(adapter); }
              catch (Throwable ignored) {}
              Thread.sleep(250);
              try { MH_G_MAIN_LOOP_QUIT.invokeExact(mainLoop); }
              catch (Throwable ignored) {}
          } catch (InterruptedException ie) {
              Thread.currentThread().interrupt();
          }
      }, "scan-stopper");
      stopper.setDaemon(true);
      stopper.start();
  }

  /**
   * Starts the GLib main loop and blocks until it is stopped.
   * @param mainLoop a native pointer to the GLib main loop
   * @throws Throwable if the native call fails
   */
  private static void runLoop(MemorySegment mainLoop) throws Throwable {
      MH_G_MAIN_LOOP_RUN.invokeExact(mainLoop);
  }

  /**
   * Adapter freigeben.
   * 
   * @param adapter a native pointer to the Bluetooth adapter
   */
  private static void freeAdapter(MemorySegment adapter) {
      try { MH_ADAPTER_FREE.invokeExact(adapter); }
      catch (Throwable ignored) {}
  }

}