package janki.internal;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

/**
 * Scannen nach Bluetooth-Geräten über BluezInC.
 *
 * Ziel dieses Schritts:
 * - Upcall (Callback) mit Java FFM demonstrieren
 * - BluezInC ruft unseren Java-Callback auf, sobald ein Gerät gefunden wird
 *
 * Wichtig:
 * - kein GUI
 * - CLI reicht als Nachweis
 * - sauberer Ablauf: callback setzen -> start discovery -> warten -> stop discovery
 */
public final class BincScanFfm {

private static final java.lang.foreign.Linker LINKER = BluezInCNative.LINKER;

// MethodHandles werden erst initialisiert, nachdem die native Library geladen ist.
  private static volatile boolean initialized;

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

  private BincScanFfm() {}

  /**
   * Initialisiert alle Downcalls. Muss erst passieren, nachdem libBinc.so und gio-2.0 geladen sind.
   */
  private static void initDowncallsIfNeeded() {
    if (initialized) return;
    synchronized (BincScanFfm.class) {
      if (initialized) return;

      // Jetzt sind die Libraries geladen -> loaderLookup() findet Symbole
      MH_G_BUS_GET_SYNC = BluezInCNative.downcall("g_bus_get_sync",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_ADAPTER_GET_DEFAULT = BluezInCNative.downcall("binc_adapter_get_default",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_ADAPTER_FREE = BluezInCNative.downcall("binc_adapter_free",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_SET_DISCOVERY_CB = BluezInCNative.downcall("binc_adapter_set_discovery_cb",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_START_DISCOVERY = BluezInCNative.downcall("binc_adapter_start_discovery",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_STOP_DISCOVERY = BluezInCNative.downcall("binc_adapter_stop_discovery",
          FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

      MH_DEVICE_GET_ADDRESS = BluezInCNative.downcall("binc_device_get_address",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_DEVICE_GET_NAME = BluezInCNative.downcall("binc_device_get_name",
          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

      MH_G_MAIN_LOOP_NEW = BluezInCNative.downcall("g_main_loop_new",
    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

MH_G_MAIN_LOOP_RUN = BluezInCNative.downcall("g_main_loop_run",
    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

MH_G_MAIN_LOOP_QUIT = BluezInCNative.downcall("g_main_loop_quit",
    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

System.out.println("[scan] downcalls initialized: main_loop_new=" + (MH_G_MAIN_LOOP_NEW != null));

      initialized = true;
    }
  }

  /**
   * C-String (char*) -> Java String (UTF-8).
   * Wir lesen bis '\0' und begrenzen die maximale Länge (Sicherheit).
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
   * Java-Seite für den Discovery-Callback.
   * Diese Schnittstelle gehört zur OO-Hülle in Java.
   */
  @FunctionalInterface
  public interface DeviceFoundListener {
    void onDeviceFound(String address, String name);
  }

  /**
   * Führt einen Scan für "durationMs" Millisekunden aus und ruft bei jedem gefundenen Gerät den Listener auf.
   */
public static void scan(long durationMs, DeviceFoundListener listener) {
  NativeLibraries.loadBluezInc();
  initDowncallsIfNeeded();

  // Main loop in diesem Thread laufen lassen (wichtig!)
  final MemorySegment mainLoop;
  try {
    mainLoop = (MemorySegment) MH_G_MAIN_LOOP_NEW.invokeExact(MemorySegment.NULL, 0);
  } catch (Throwable t) {
    throw new RuntimeException("g_main_loop_new failed", t);
  }

  try (Arena arena = Arena.ofShared()) {

    MemorySegment dbusConn;
    try {
      dbusConn = (MemorySegment) MH_G_BUS_GET_SYNC.invokeExact(
          BluezInCNative.G_BUS_TYPE_SYSTEM,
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
      // Callback stub bauen + registrieren
      FunctionDescriptor cbDesc = FunctionDescriptor.ofVoid(
          ValueLayout.ADDRESS, // Adapter*
          ValueLayout.ADDRESS  // Device*
      );

      CallbackState.set(listener);

      MethodHandle javaCb = CallbackState.discoveryCallbackHandle();
      MemorySegment cbStub = LINKER.upcallStub(javaCb, cbDesc, arena);

      MH_SET_DISCOVERY_CB.invokeExact(adapter, cbStub);

      // Discovery starten
      MH_START_DISCOVERY.invokeExact(adapter);

      // Stopper: nach durationMs stop discovery + quit loop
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

      // Jetzt blockierend laufen lassen -> Callbacks kommen rein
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
   * Kleine Hilfsklasse, um den Listener in einem statischen Callback erreichbar zu machen.
   *
   * Hinweis:
   * - Das ist bewusst einfach und "studentisch".
   * - Später (bei Multi-Connections) kann man das eleganter designen.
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
     * Diese Methode wird aus C heraus aufgerufen (via upcallStub).
     * Signatur muss exakt passen: void (ADDRESS, ADDRESS)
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