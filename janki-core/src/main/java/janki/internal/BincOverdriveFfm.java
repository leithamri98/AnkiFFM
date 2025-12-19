package janki.internal;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;

import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Minimaler "Anki Overdrive Connect + Write" Prototyp über BluezInC + Java FFM.
 *
 * Ziel:
 * - Gerät per MAC-Adresse holen
 * - verbinden (async)
 * - wenn Services resolved: SDK Mode aktivieren + Speed senden
 */
public final class BincOverdriveFfm {

// UUID-Strings
private static final String ANKI_SERVICE_UUID = "be15beef-6186-407e-8381-0bd89c4d8df4";
private static final String ANKI_WRITE_UUID   = "be15bee1-6186-407e-8381-0bd89c4d8df4";

private static final int LOG_WARN = 2; // BluezInC log level

// ============================================================
// FFM bootstrap (linker, symbol lookup, downcalls)
// ============================================================

  private static final Linker LINKER = BluezInCNative.LINKER;

  // lazy init (wichtig: erst nach loadLibrary)
  private static volatile boolean initialized;

  // --- MethodHandles (Downcalls) ---
  private static MethodHandle MH_G_BUS_GET_SYNC;

  private static MethodHandle MH_ADAPTER_GET_DEFAULT;
  private static MethodHandle MH_ADAPTER_FREE;

  private static MethodHandle MH_ADAPTER_GET_DEVICE_BY_ADDRESS;

  private static MethodHandle MH_DEVICE_SET_CONN_STATE_CB;
  private static MethodHandle MH_DEVICE_SET_SERVICES_RESOLVED_CB;

  private static MethodHandle MH_DEVICE_CONNECT;

  private static MethodHandle MH_DEVICE_WRITE_CHAR;

  private static MethodHandle MH_G_MAIN_LOOP_NEW;
  private static MethodHandle MH_G_MAIN_LOOP_RUN;
  private static MethodHandle MH_G_MAIN_LOOP_QUIT;

// BluezInC logger (logger.h)
private static MethodHandle MH_LOG_SET_LEVEL;


  // GByteArray helpers (glib)
  private static MethodHandle MH_G_BYTE_ARRAY_NEW;
  private static MethodHandle MH_G_BYTE_ARRAY_APPEND;
  // Optional: später unref/free (lassen wir im Demo weg, um keine Use-after-free zu riskieren)

  private BincOverdriveFfm() {}

  private static void initDowncallsIfNeeded() {
  if (initialized) return;
  synchronized (BincOverdriveFfm.class) {
    if (initialized) return;

    // BluezInC logging
    MH_LOG_SET_LEVEL = BluezInCNative.downcall("log_set_level",
        FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT));

    // DBus + adapter/device
    MH_G_BUS_GET_SYNC = BluezInCNative.downcall("g_bus_get_sync",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_ADAPTER_GET_DEFAULT = BluezInCNative.downcall("binc_adapter_get_default",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_ADAPTER_FREE = BluezInCNative.downcall("binc_adapter_free",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    MH_ADAPTER_GET_DEVICE_BY_ADDRESS = BluezInCNative.downcall("binc_adapter_get_device_by_address",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // Callbacks + connect
    MH_DEVICE_SET_CONN_STATE_CB = BluezInCNative.downcall("binc_device_set_connection_state_change_cb",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_DEVICE_SET_SERVICES_RESOLVED_CB = BluezInCNative.downcall("binc_device_set_services_resolved_cb",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    MH_DEVICE_CONNECT = BluezInCNative.downcall("binc_device_connect",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // Write to characteristic (gboolean)
    MH_DEVICE_WRITE_CHAR = BluezInCNative.downcall("binc_device_write_char",
        FunctionDescriptor.of(
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS, 
            ValueLayout.JAVA_INT
        ));

    // GLib main loop
    MH_G_MAIN_LOOP_NEW = BluezInCNative.downcall("g_main_loop_new",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

    MH_G_MAIN_LOOP_RUN = BluezInCNative.downcall("g_main_loop_run",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    MH_G_MAIN_LOOP_QUIT = BluezInCNative.downcall("g_main_loop_quit",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // GByteArray helpers
    MH_G_BYTE_ARRAY_NEW = BluezInCNative.downcall("g_byte_array_new",
        FunctionDescriptor.of(ValueLayout.ADDRESS));

    MH_G_BYTE_ARRAY_APPEND = BluezInCNative.downcall("g_byte_array_append",
        FunctionDescriptor.of(
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT
        ));

    initialized = true;
  }
}

  // ---- einfache C-String Reader (nur für Debug, falls wir später Namen ausgeben) ----
  private static String readCStringUtf8(MemorySegment cStringPtr) {
    if (cStringPtr == MemorySegment.NULL) return null;
    MemorySegment view = cStringPtr.reinterpret(512);

    ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);
    for (long i = 0; i < 512; i++) {
      byte b = view.get(ValueLayout.JAVA_BYTE, i);
      if (b == 0) break;
      bytes.write(b);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  // ---- Anki Nachrichten ----

  // ---- Callback State (einfach & studentisch) ----
  private static final class State {
    static volatile MemorySegment device = MemorySegment.NULL;
    static volatile MemorySegment mainLoop = MemorySegment.NULL;

    static volatile Arena arena; // damit wir in callbacks Zugriff haben
    static volatile boolean servicesReady;
    static volatile boolean connected;

    static volatile Runnable onReady;            // fired when services resolved
    static volatile Runnable onConnected;        // optional: fired when connected
    static volatile Consumer<byte[]> onNotify;
    static volatile BiConsumer<String, Throwable> onError;

    static volatile Thread loopThread;
  }

  // ConnectionState enum Werte aus header:
  // BINC_DISCONNECTED=0, BINC_CONNECTED=1, BINC_CONNECTING=2, BINC_DISCONNECTING=3
  private static final int BINC_CONNECTED = 1;

  // WriteType enum Werte aus header:
  private static final int WITHOUT_RESPONSE = 1;

  /**
   * Callback: ConnectionStateChangedCallback(Device*, ConnectionState, const GError*)
   */
  private static void onConnectionStateChanged(MemorySegment device, int state, MemorySegment errorPtr) {
  if (state == BINC_CONNECTED) {
    State.connected = true;
    System.out.println("Connected.");
    Runnable cb = State.onConnected;
    if (cb != null) cb.run();
  } else {
    // optional: handle disconnect states
  }
}

  // Reduce native library logging to keep CLI output readable.
  private static void quietBluezInc() {
    try {
      initDowncallsIfNeeded();
      MH_LOG_SET_LEVEL.invokeExact(LOG_WARN); 
    } catch (Throwable t) {
      System.err.println("[warn] could not configure BluezInC logging: " + t.getMessage());
    }
  }

  /**
   * Callback: ServicesResolvedCallback(Device*)
   */
private static void onServicesResolved(MemorySegment device) {
  State.servicesReady = true;
  System.out.println("Services resolved.");

  Runnable cb = State.onReady;
  if (cb != null) cb.run();
}

// ============================================================
// FFM helper methods
// ============================================================

  private static MethodHandle mh(String name, MethodType mt) {
    try {
      return MethodHandles.lookup().findStatic(BincOverdriveFfm.class, name, mt);
    } catch (NoSuchMethodException | IllegalAccessException e) {
      throw new RuntimeException("Cannot lookup " + name, e);
    }
  }

  private static MemorySegment cString(Arena arena, String s) {
    byte[] utf8 = (s + "\0").getBytes(StandardCharsets.UTF_8);
    MemorySegment mem = arena.allocate(utf8.length, 1);
    for (int i = 0; i < utf8.length; i++) {
      mem.set(ValueLayout.JAVA_BYTE, i, utf8[i]);
    }
    return mem;
  }

  private static MemorySegment gByteArrayFromBytes(Arena arena, byte[] data) throws Throwable {
    MemorySegment arr = (MemorySegment) MH_G_BYTE_ARRAY_NEW.invokeExact();

    // Datenbuffer in Arena ablegen (glib kopiert bei append in den ByteArray)
    MemorySegment buf = arena.allocate(data.length, 1);
    for (int i = 0; i < data.length; i++) {
      buf.set(ValueLayout.JAVA_BYTE, i, data[i]);
    }

    MemorySegment appended = (MemorySegment) MH_G_BYTE_ARRAY_APPEND.invokeExact(arr, buf, data.length);
    return appended; // ist praktisch identisch zu arr, aber typkorrekt für invokeExact
  }

  /**
   * Sendet ein Kommando über binc_device_write_char an die Anki Write Characteristic.
   */
  private static void sendAnkiCommand(MemorySegment device, byte[] payload) throws Throwable {
    // Achtung: write_char braucht service_uuid + characteristic_uuid + GByteArray + writeType
    MemorySegment serviceUuid = cString(State.arena, ANKI_SERVICE_UUID);
    MemorySegment charUuid = cString(State.arena, ANKI_WRITE_UUID);

    MemorySegment byteArray = gByteArrayFromBytes(State.arena, payload);

    int ok = (int) MH_DEVICE_WRITE_CHAR.invokeExact(
        device,
        serviceUuid,
        charUuid,
        byteArray,
        WITHOUT_RESPONSE
    );

    if (ok == 0) {
      System.out.println("[write] request rejected (gboolean false)");
    }
  }

  /**
   * Öffentliche Methode: connect + send speed (über callbacks).
   *
   * @param address MAC-Adress
   * @param runMs wie lange wir die Main Loop laufen lassen (z.B. 15000)
   */

public static synchronized void connect(
    String address, Runnable onConnected, Runnable onReady, java.util.function.Consumer<byte[]> onNotify, 
    java.util.function.BiConsumer<String, Throwable> onError ) {
  
  quietBluezInc();
  NativeLibraries.loadBluezInc();
  initDowncallsIfNeeded();

  // falls schon läuft: erst sauber beenden
  if (State.arena != null || State.loopThread != null) {
    disconnect();
  }

  State.onConnected = onConnected;
  State.onReady = onReady;
  State.onNotify = onNotify; // noch unbenutzt (notify kommt später)
  State.onError = onError;

  // WICHTIG: ALLES in EINEM Thread (Setup + connect + loop)
  Thread t = new Thread(() -> {
    try {
      State.arena = Arena.ofShared();
      Arena arena = State.arena;

      MemorySegment dbusConn = (MemorySegment) MH_G_BUS_GET_SYNC.invokeExact(
          BluezInCNative.G_BUS_TYPE_SYSTEM, MemorySegment.NULL, MemorySegment.NULL);

      if (dbusConn == MemorySegment.NULL) {
        throw new IllegalStateException("DBus connection NULL");
      }

      MemorySegment adapter = (MemorySegment) MH_ADAPTER_GET_DEFAULT.invokeExact(dbusConn);
      if (adapter == MemorySegment.NULL) {
        throw new IllegalStateException("Adapter NULL");
      }

      try {
        MemorySegment addrC = cString(arena, address);
        MemorySegment device = (MemorySegment) MH_ADAPTER_GET_DEVICE_BY_ADDRESS.invokeExact(adapter, addrC);
        if (device == MemorySegment.NULL) {
          throw new IllegalStateException("Device not found for address: " + address);
        }
        State.device = device;

        // Callbacks (Upcalls)
        FunctionDescriptor connCbDesc = FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS
        );
        MemorySegment connCbStub = LINKER.upcallStub(
            mh("onConnectionStateChanged",
                MethodType.methodType(void.class, MemorySegment.class, int.class, MemorySegment.class)),
            connCbDesc,
            arena
        );
        MH_DEVICE_SET_CONN_STATE_CB.invokeExact(device, connCbStub);

        FunctionDescriptor servicesCbDesc = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS);
        MemorySegment servicesCbStub = LINKER.upcallStub(
            mh("onServicesResolved",
                MethodType.methodType(void.class, MemorySegment.class)),
            servicesCbDesc,
            arena
        );
        MH_DEVICE_SET_SERVICES_RESOLVED_CB.invokeExact(device, servicesCbStub);

        // Main loop (im selben Thread laufen lassen!)
        MemorySegment mainLoop = (MemorySegment) MH_G_MAIN_LOOP_NEW.invokeExact(MemorySegment.NULL, 0);
        State.mainLoop = mainLoop;

        // Connect starten (auch im selben Thread)
        MH_DEVICE_CONNECT.invokeExact(device);

        // Jetzt loop run (gleicher Thread)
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

public static void connectBlocking(String address, long timeoutMs) {
  final Object lock = new Object();
  final boolean[] ready = { false };
  final RuntimeException[] err = { null };

  // Wir nutzen DEINE connect(...) und warten bis onReady kommt.
  connect(
      address,
      () -> {
        // optional: nichts
      },
      () -> { // onReady
        synchronized (lock) {
          ready[0] = true;
          lock.notifyAll();
        }
      },
      (data) -> {
        // optional: ignore notifications in simple API
      },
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

public static synchronized void disconnect() {
  // main loop beenden
  try {
    if (State.mainLoop != MemorySegment.NULL) {
      MH_G_MAIN_LOOP_QUIT.invokeExact(State.mainLoop);
    }
  } catch (Throwable ignored) {}

  // arena schließen (macht callbacks ungültig -> ok, weil wir disconnecten)
  try {
    if (State.arena != null) {
      State.arena.close();
    }
  } catch (Throwable ignored) {}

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

}