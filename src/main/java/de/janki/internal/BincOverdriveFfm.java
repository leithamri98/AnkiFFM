package de.janki.internal;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;

import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Native connection + write support for Anki Overdrive using BluezInC and Java FFM.
 *
 * It encapsulates:
 * - connecting to a device by Bluetooth MAC address
 * - waiting for BlueZ service discovery ("services resolved")
 * - writing raw command frames to the Anki WRITE characteristic
 * - running the GLib main loop required by BluezInC callbacks
 */
public final class BincOverdriveFfm {

  // Anki Overdrive GATT identifiers
  private static final String ANKI_SERVICE_UUID = "be15beef-6186-407e-8381-0bd89c4d8df4";
  private static final String ANKI_WRITE_UUID   = "be15bee1-6186-407e-8381-0bd89c4d8df4";

  // BluezInC log level (logger.h): keep console output readable
  private static final int LOG_WARN = 2; // BluezInC log level

  private static final Linker LINKER = BluezInCFfm.LINKER;

  // Lazy init (only after native libraries are loaded)
  private static volatile boolean initialized;

  // --- MethodHandles (Downcalls) ---
  private static MethodHandle MH_G_BUS_GET_SYNC;

  private static MethodHandle MH_ADAPTER_GET_DEFAULT;
  private static MethodHandle MH_ADAPTER_FREE;

  private static MethodHandle MH_ADAPTER_GET_DEVICE_BY_ADDRESS;

  private static MethodHandle MH_DEVICE_SET_CONN_STATE_CB;
  private static MethodHandle MH_DEVICE_SET_SERVICES_RESOLVED_CB;

  private static MethodHandle MH_DEVICE_CONNECT;
  private static MethodHandle MH_DEVICE_DISCONNECT;

  private static MethodHandle MH_DEVICE_WRITE_CHAR;

  private static MethodHandle MH_G_MAIN_LOOP_NEW;
  private static MethodHandle MH_G_MAIN_LOOP_RUN;
  private static MethodHandle MH_G_MAIN_LOOP_QUIT;

  private static MethodHandle MH_LOG_SET_LEVEL;

  // GByteArray helpers (glib)
  private static MethodHandle MH_G_BYTE_ARRAY_NEW;
  private static MethodHandle MH_G_BYTE_ARRAY_APPEND;
  // Optional: später unref/free (lassen wir im Demo weg, um keine Use-after-free zu riskieren)

  private BincOverdriveFfm() {

  }

  /**
   * Initializes all native downcalls. Must only run after native libraries are loaded.
   */
  private static void initDowncallsIfNeeded() {
   if (initialized) return;
    synchronized (BincOverdriveFfm.class) {
      if (initialized) return;

    // BluezInC logging
    MH_LOG_SET_LEVEL = BluezInCFfm.downcall("log_set_level",
        FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT));

    // DBus + adapter/device
    MH_G_BUS_GET_SYNC = BluezInCFfm.downcall("g_bus_get_sync",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_ADAPTER_GET_DEFAULT = BluezInCFfm.downcall("binc_adapter_get_default",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_ADAPTER_FREE = BluezInCFfm.downcall("binc_adapter_free",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    MH_ADAPTER_GET_DEVICE_BY_ADDRESS = BluezInCFfm.downcall("binc_adapter_get_device_by_address",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // Callbacks + connect
    MH_DEVICE_SET_CONN_STATE_CB = BluezInCFfm.downcall("binc_device_set_connection_state_change_cb",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_DEVICE_SET_SERVICES_RESOLVED_CB = BluezInCFfm.downcall("binc_device_set_services_resolved_cb",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_DEVICE_CONNECT = BluezInCFfm.downcall("binc_device_connect",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

        MH_DEVICE_DISCONNECT = BluezInCFfm.downcall(
    "binc_device_disconnect",
    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS) // Device*
);

    // Write to characteristic (returns gboolean)
    // binc_device_write_char(Device*, serviceUuid, charUuid, GByteArray*, writeType) -> gboolean
    MH_DEVICE_WRITE_CHAR = BluezInCFfm.downcall("binc_device_write_char",
        FunctionDescriptor.of(
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS, 
            ValueLayout.JAVA_INT
        ));

    // GLib main loop
    MH_G_MAIN_LOOP_NEW = BluezInCFfm.downcall("g_main_loop_new",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

    MH_G_MAIN_LOOP_RUN = BluezInCFfm.downcall("g_main_loop_run",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    MH_G_MAIN_LOOP_QUIT = BluezInCFfm.downcall("g_main_loop_quit",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // GByteArray helpers
    MH_G_BYTE_ARRAY_NEW = BluezInCFfm.downcall("g_byte_array_new",
        FunctionDescriptor.of(ValueLayout.ADDRESS));

    MH_G_BYTE_ARRAY_APPEND = BluezInCFfm.downcall("g_byte_array_append",
        FunctionDescriptor.of(
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT
        ));

    initialized = true;
    }
  }

  // ---------------------------------------------------------------------------
  // Internal state (lifetime tied to GLib main loop + arena)
  // ---------------------------------------------------------------------------

  private static final class State {
    static volatile MemorySegment device = MemorySegment.NULL;
    static volatile MemorySegment mainLoop = MemorySegment.NULL;

    // Arena owning upcall stubs and temporary C strings used while connected
    static volatile Arena arena; 

    static volatile boolean servicesReady;

    static volatile boolean connected;

    static volatile Runnable onReady;            // fired when services resolved
    static volatile Runnable onConnected;        // optional: fired when connected
    static volatile Consumer<byte[]> onNotify;
    static volatile BiConsumer<String, Throwable> onError;

    static volatile Thread loopThread;
  }

  // Values from BluezInC headers:
  // ConnectionState: DISCONNECTED=0, CONNECTED=1, CONNECTING=2, DISCONNECTING=3
  private static final int BINC_CONNECTED = 1;

  // WriteType enum Werte aus header:
  private static final int WITHOUT_RESPONSE = 1;

   /**
   * Native callback: ConnectionStateChangedCallback(Device*, ConnectionState, const GError*)
   *
   * Called by BluezInC from the GLib main loop thread.
   */
  static void onConnectionStateChanged(MemorySegment device, int state, MemorySegment errorPtr) {
    if (state == BINC_CONNECTED) {
      State.connected = true;
      System.out.println("Connected.");
      Runnable cb = State.onConnected;
      if (cb != null) cb.run();
    } 
  }

  /**
   * Native callback: ServicesResolvedCallback(Device*)
   *
   * Called once BlueZ finished service discovery and GATT is available.
   */
  static void onServicesResolved(MemorySegment device) {
    State.servicesReady = true;
    System.out.println("Services resolved.");

    Runnable cb = State.onReady;
    if (cb != null) cb.run();
  }

  /**
   * Reduce BluezInC logging (best-effort). Should be called only after downcalls are initialized.
   */
  private static void quietBluezInc() {
    try {
      initDowncallsIfNeeded();
      MH_LOG_SET_LEVEL.invokeExact(LOG_WARN); 
    } catch (Throwable t) {
      System.err.println("[warn] could not configure BluezInC logging: " + t.getMessage());
    }
  }

// ============================================================
// Write helpers
// ============================================================

  /**
   * Creates a GByteArray containing the given bytes.
   *
   * Note: g_byte_array_append copies the bytes into the GByteArray.
   * The temporary buffer is allocated in the provided arena.
   */
  private static MemorySegment gByteArrayFromBytes(Arena arena, byte[] data) throws Throwable {
    MemorySegment arr = (MemorySegment) MH_G_BYTE_ARRAY_NEW.invokeExact();

    
    MemorySegment buf = arena.allocate(data.length, 1);
    for (int i = 0; i < data.length; i++) {
      buf.set(ValueLayout.JAVA_BYTE, i, data[i]);
    }

    MemorySegment appended = (MemorySegment) MH_G_BYTE_ARRAY_APPEND.invokeExact(arr, buf, data.length);
    return appended; 
  }

  /**
   * Sends a raw Anki command frame to the vehicle via the WRITE characteristic.
   */
  private static void sendAnkiCommand(MemorySegment device, byte[] payload) throws Throwable {
    MemorySegment serviceUuid = BluezInCFfm.cString(State.arena, ANKI_SERVICE_UUID);
    MemorySegment charUuid = BluezInCFfm.cString(State.arena, ANKI_WRITE_UUID);

    MemorySegment byteArray = gByteArrayFromBytes(State.arena, payload);

    int ok = (int) MH_DEVICE_WRITE_CHAR.invokeExact(
        device,
        serviceUuid,
        charUuid,
        byteArray,
        WITHOUT_RESPONSE
    );

    if (ok == 0) {
      //gboolean false
      System.out.println("[write] request rejected (gboolean false)");
    }
  }

  // ---------------------------------------------------------------------------
  // Public entry points used by the Java API layer
  // ---------------------------------------------------------------------------

/**
   * Starts an asynchronous connect procedure and runs the GLib main loop
   * in a dedicated daemon thread.
   *
   * @param address     Bluetooth MAC address
   * @param onConnected optional callback when connection state becomes CONNECTED
   * @param onReady     callback when services are resolved (GATT ready)
   * @param onNotify    unused here (notifications handled in BincReadFfm)
   * @param onError     callback for failures
   */
public static synchronized void connect(
    String address, Runnable onConnected, 
    Runnable onReady, 
    java.util.function.Consumer<byte[]> onNotify, 
    java.util.function.BiConsumer<String, Throwable> onError 
  ) {
  
  quietBluezInc();
  NativeLibraries.loadBluezInc();
  initDowncallsIfNeeded();

  // If a previous loop is active, stop it first.
  if (State.arena != null || State.loopThread != null) {
    disconnect();
  }

  State.onConnected = onConnected;
  State.onReady = onReady;
  State.onError = onError;

  // WICHTIG: ALLES in EINEM Thread (Setup + connect + loop)
  Thread t = new Thread(() -> {
    try {
      State.arena = Arena.ofShared();
      Arena arena = State.arena;

      MemorySegment dbusConn = (MemorySegment) MH_G_BUS_GET_SYNC.invokeExact(
          BluezInCFfm.G_BUS_TYPE_SYSTEM, MemorySegment.NULL, MemorySegment.NULL);

      if (dbusConn == MemorySegment.NULL) {
        throw new IllegalStateException("DBus connection NULL");
      }

      MemorySegment adapter = (MemorySegment) MH_ADAPTER_GET_DEFAULT.invokeExact(dbusConn);
      if (adapter == MemorySegment.NULL) {
        throw new IllegalStateException("Adapter NULL");
      }

      try {
        MemorySegment addrC = BluezInCFfm.cString(arena, address);
        MemorySegment device = (MemorySegment) MH_ADAPTER_GET_DEVICE_BY_ADDRESS.invokeExact(adapter, addrC);
        if (device == MemorySegment.NULL) {
          throw new IllegalStateException("Device not found for address: " + address);
        }
        State.device = device;

        // Register connection callback (upcall stub)
        FunctionDescriptor connCbDesc = FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS
        );
        MemorySegment connCbStub = LINKER.upcallStub(
            BluezInCFfm.mh(BincOverdriveFfm.class,"onConnectionStateChanged",
                MethodType.methodType(void.class, MemorySegment.class, int.class, MemorySegment.class)),
            connCbDesc,
            arena
        );
        MH_DEVICE_SET_CONN_STATE_CB.invokeExact(device, connCbStub);

        // Register services resolved callback (upcall stub)
        FunctionDescriptor servicesCbDesc = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS);
        MemorySegment servicesCbStub = LINKER.upcallStub(
            BluezInCFfm.mh(BincOverdriveFfm.class,"onServicesResolved",
                MethodType.methodType(void.class, MemorySegment.class)),
            servicesCbDesc,
            arena
        );
        MH_DEVICE_SET_SERVICES_RESOLVED_CB.invokeExact(device, servicesCbStub);

        // Create + run GLib main loop in this thread
        MemorySegment mainLoop = (MemorySegment) MH_G_MAIN_LOOP_NEW.invokeExact(MemorySegment.NULL, 0);
        State.mainLoop = mainLoop;

        // Start connect (async, progress delivered via callbacks)
        MH_DEVICE_CONNECT.invokeExact(device);

        //  Block here; callbacks occur on this loop thread.
        MH_G_MAIN_LOOP_RUN.invokeExact(mainLoop);

      } finally {
        try { MH_ADAPTER_FREE.invokeExact(adapter); } catch (Throwable ignored) {}
      }

    } catch (Throwable e) {
      var err = State.onError;
      if (err != null) err.accept("connect/mainloop failed", e);
    }
  }, "binc-thread");

  t.setDaemon(true);
  State.loopThread = t;
  t.start();
}

  /**
   * Synchronous convenience wrapper: waits until "services resolved" or timeout.
   */
  public static void connectBlocking(String address, long timeoutMs) {

     // ensure clean slate
  try { disconnect(); } catch (Throwable ignored) {}
  try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }

    final Object lock = new Object();
    final boolean[] ready = { false };
    final RuntimeException[] err = { null };

    connect(
      address,
      null,
      () -> { 
        synchronized (lock) {
          ready[0] = true;
          lock.notifyAll();
        }
      },
      null,
      (msg, t) -> { // onError
        synchronized (lock) {
          err[0] = new RuntimeException(msg, t);
          lock.notifyAll();
        }
      }
  );

  long deadline = System.currentTimeMillis() + timeoutMs;

  synchronized (lock) {
    while (!ready[0] && err[0] == null) {
      long remaining = deadline - System.currentTimeMillis();
      if (remaining <= 0) break;
      try {
        lock.wait(remaining);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new RuntimeException("Interrupted while waiting for ready", e);
      }
    }
  }

  if (err[0] != null) throw err[0];
  if (!ready[0]) {
    try { disconnect(); } catch (Throwable ignored) {}
    throw new IllegalStateException("Timeout waiting for services resolved (onReady)");
  }
}

  /**
   * Writes a raw command frame to the vehicle.
   * Requires an active connection and resolved services.
   */
  public static synchronized void write(byte[] payload) {
    if (payload == null || payload.length == 0) return;
    if (State.device == MemorySegment.NULL || State.arena == null) {
      throw new IllegalStateException("Not connected (device/arena missing)");
    }
    if (!State.servicesReady) {
      throw new IllegalStateException("Services not resolved yet (wait for onReady)");
    }

    try {
      sendAnkiCommand(State.device, payload);
    } catch (Throwable t) {
      BiConsumer<String, Throwable> err = State.onError;
      if (err != null) err.accept("connect failed", t);
    
  }
}

 /**
   * Stops the GLib main loop and releases native resources.
   */
public static synchronized void disconnect() {

  // 0) stop notifications first (prevents callbacks keeping the link active)
  try { stopReadNotifications(); } catch (Throwable ignored) {}

  // 1) ask BlueZ/BluezInC to disconnect the device
  try {
    if (State.device != MemorySegment.NULL) {
      MH_DEVICE_DISCONNECT.invokeExact(State.device);
    }
  } catch (Throwable t) {
    System.err.println("[warn] device_disconnect failed: " + t.getMessage());
  }

  // 2) quit GLib main loop
  try {
    if (State.mainLoop != MemorySegment.NULL) {
      MH_G_MAIN_LOOP_QUIT.invokeExact(State.mainLoop);
    }
  } catch (Throwable ignored) {}

  // optional: give BlueZ a short moment
  try { Thread.sleep(200); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }

  // 3) close arena (invalidates upcall stubs)
  try {
    if (State.arena != null) {
      State.arena.close();
    }
  } catch (Throwable ignored) {}

  // 4) reset state
  State.device = MemorySegment.NULL;
  State.mainLoop = MemorySegment.NULL;
  State.arena = null;
  State.connected = false;
  State.servicesReady = false;
  State.onReady = null;
  State.onConnected = null;
  State.onError = null;
  State.loopThread = null;
}

   /**
   * Starts BLE notifications on the Anki READ characteristic.
   * Delegates to {@link BincReadFfm}.
   */
  public static void startReadNotifications(java.util.function.Consumer<byte[]> onNotify) {
    if (State.device == MemorySegment.NULL) {
      throw new IllegalStateException("Device not connected");
    }
    BincReadFfm.startAnkiReadNotifications(State.device, onNotify);
  }

  /**
   * Stops notifications. Delegates to {@link BincReadFfm}.
   */
  public static void stopReadNotifications() {
    BincReadFfm.stopNotifications();
  }

}