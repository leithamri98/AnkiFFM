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
 *
 * High-level flow:
 * 1) Create GLib main loop
 * 2) Connect to system D-Bus (BlueZ)
 * 3) Get default adapter
 * 4) Register discovery callback (upcall stub)
 * 5) Start discovery
 * 6) Run GLib main loop until timeout, then stop discovery
 */
public final class BincScanFfm {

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

  private BincScanFfm() {

  }

/**
   * Initializes all required downcalls.
   * Must run only after the native libraries have been loaded.
   */
  private static void initDowncallsIfNeeded() {
    if (initialized) return;
    synchronized (BincScanFfm.class) {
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

  System.out.println("[scan] downcalls initialized: main_loop_new=" + (MH_G_MAIN_LOOP_NEW != null));

      initialized = true;
    }
  }

  /**
   * Converts a native null-terminated UTF-8 C string to a Java String.
   * The read is bounded to avoid scanning arbitrary memory.
   */
  private static String readCStringUtf8(MemorySegment cStringPtr) {
    if (cStringPtr == MemorySegment.NULL) return null;

    MemorySegment view = cStringPtr.reinterpret(4096);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);

    for (long i = 0; i < 4096; i++) {
      byte b = view.get(ValueLayout.JAVA_BYTE, i);
      if (b == 0) break;
      bytes.write(b);
    }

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

    // Main loop in diesem Thread laufen lassen (wichtig!)
    final MemorySegment mainLoop;
    try {
      mainLoop = (MemorySegment) MH_G_MAIN_LOOP_NEW.invokeExact(MemorySegment.NULL, 0);
    } catch (Throwable t) {
      throw new RuntimeException("g_main_loop_new failed", t);
    }

    // Keep the upcall stub alive for the whole scan duration.
    try (Arena arena = Arena.ofShared()) {

      MemorySegment dbusConn;
      try {
        dbusConn = (MemorySegment) MH_G_BUS_GET_SYNC.invokeExact(
          BluezInCFfm.G_BUS_TYPE_SYSTEM,
          MemorySegment.NULL,
          MemorySegment.NULL
        );
      } catch (Throwable t) {
        throw new RuntimeException("g_bus_get_sync failed", t);
      }

      if (dbusConn == MemorySegment.NULL) {
        throw new IllegalStateException("DBus connection is NULL (is BlueZ running?)");
      }

      MemorySegment adapter;
      try {
        adapter = (MemorySegment) MH_ADAPTER_GET_DEFAULT.invokeExact(dbusConn);
      } catch (Throwable t) {
        throw new RuntimeException("binc_adapter_get_default failed", t);
      }

      if (adapter == MemorySegment.NULL) {
        throw new IllegalStateException("Adapter is NULL (no hci device?)");
      }

      try {
        // Register discovery callback via upcall stub.
        FunctionDescriptor cbDesc = FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, // Adapter*
            ValueLayout.ADDRESS  // Device*
        );

        CallbackState.set(listener);

        MethodHandle javaCb = CallbackState.discoveryCallbackHandle();
        MemorySegment cbStub = LINKER.upcallStub(javaCb, cbDesc, arena);

        MH_SET_DISCOVERY_CB.invokeExact(adapter, cbStub);

        // Start discovery.
        MH_START_DISCOVERY.invokeExact(adapter);

      // Stopper thread: stop discovery and quit loop after durationMs.
      Thread stopper = new Thread(() -> {
        try {
          Thread.sleep(durationMs);

          try { MH_STOP_DISCOVERY.invokeExact(adapter); } catch (Throwable ignored) {}

          // kleine Pause, damit DBus-Call fertig wird
          try { Thread.sleep(250); } catch (InterruptedException ignored) {}

          try { MH_G_MAIN_LOOP_QUIT.invokeExact(mainLoop); } catch (Throwable ignored) {}
        } catch (InterruptedException ie) {
          Thread.currentThread().interrupt();
        }
      }, "scan-stopper");
      stopper.setDaemon(true);
      stopper.start();

      // Run GLib main loop (blocks until quit).
      MH_G_MAIN_LOOP_RUN.invokeExact(mainLoop);

    } catch (Throwable t) {
      throw new RuntimeException("Scan failed", t);

    } finally {
      try { MH_ADAPTER_FREE.invokeExact(adapter); } catch (Throwable ignored) {}
      CallbackState.clear();
    }

  } catch (Throwable t) {
    throw new RuntimeException(t);
  }
}

  /**
   * Simple static state holder used by the upcall callback.
   *
   * Note: This is sufficient for a single scan operation.
   * For concurrent scans, this would need redesign.
   */
  private static final class CallbackState {
    private static volatile DeviceFoundListener listener;

    private CallbackState() {}

    static void set(DeviceFoundListener l) {
      listener = l;
    }

    static void clear() {
      listener = null;
    }

    /**
     * Called from native code (BluezInC) via FFM upcall stub.
     * Signature must match the callback signature expected by BluezInC:
     *   void (*cb)(Adapter*, Device*)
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
     * Liefert den MethodHandle auf onDiscoveryResult(...) zurück.
     */
    static MethodHandle discoveryCallbackHandle() {
      try {
        return java.lang.invoke.MethodHandles.lookup().findStatic(
            CallbackState.class,
            "onDiscoveryResult",
            java.lang.invoke.MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class)
        );
      } catch (NoSuchMethodException | IllegalAccessException e) {
        throw new RuntimeException("Cannot lookup callback method", e);
      }
    }
  }
}