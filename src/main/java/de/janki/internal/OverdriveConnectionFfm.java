package de.janki.internal;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;

import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;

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
public final class OverdriveConnectionFfm {

  // Anki Overdrive GATT identifiers
  private static final String ANKI_SERVICE_UUID = "be15beef-6186-407e-8381-0bd89c4d8df4";
  private static final String ANKI_WRITE_UUID   = "be15bee1-6186-407e-8381-0bd89c4d8df4";

  // BluezInC log level (logger.h): keep console output readable
  private static final int LOG_WARN = 2; // BluezInC log level

  // Java FFM linker used to create native downcalls and upcalls
  private static final Linker LINKER = BluezInCFfm.LINKER;

  // Indicates whether native function bindings were already initialized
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

  private OverdriveConnectionFfm() {}

  /** 
   * Initializes all native downcalls. Must only run after native libraries are loaded.
   */
  private static void initDowncallsIfNeeded() {
  
   // Avoid re-initializing if already done
    if (initialized) return;
    
    synchronized (OverdriveConnectionFfm.class) {

      // Double-check inside synchronized block
      if (initialized) return;

    // BluezInC logging level
    MH_LOG_SET_LEVEL = BluezInCFfm.downcall("log_set_level",
        FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT));

    // DBus + adapter/device : open connection to the system bus
    MH_G_BUS_GET_SYNC = BluezInCFfm.downcall("g_bus_get_sync",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // BlueZ: get the default Bluetooth adapter
    MH_ADAPTER_GET_DEFAULT = BluezInCFfm.downcall("binc_adapter_get_default",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // BlueZ: release adapter resources
    MH_ADAPTER_FREE = BluezInCFfm.downcall("binc_adapter_free",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // BlueZ: find a device by its Bluetooth address
    MH_ADAPTER_GET_DEVICE_BY_ADDRESS = BluezInCFfm.downcall("binc_adapter_get_device_by_address",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // Register callback for connection state changes
    MH_DEVICE_SET_CONN_STATE_CB = BluezInCFfm.downcall("binc_device_set_connection_state_change_cb",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // Register callback triggered when services are discovered
    MH_DEVICE_SET_SERVICES_RESOLVED_CB = BluezInCFfm.downcall("binc_device_set_services_resolved_cb",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // Register callback triggered when services are discovered    
    MH_DEVICE_CONNECT = BluezInCFfm.downcall("binc_device_connect",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // Disconnect from the device
    MH_DEVICE_DISCONNECT = BluezInCFfm.downcall("binc_device_disconnect",
    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS) // Device*
);

    // Write to characteristic (returns gboolean)
    // binc_device_write_char(Device*, serviceUuid, charUuid, GByteArray*, writeType) -> gboolean
    MH_DEVICE_WRITE_CHAR = BluezInCFfm.downcall("binc_device_write_char",
        FunctionDescriptor.of(
            ValueLayout.JAVA_INT,     // return value (gboolean)
            ValueLayout.ADDRESS,      // Device*
            ValueLayout.ADDRESS,      // service UUID
            ValueLayout.ADDRESS,      // characteristic UUID
            ValueLayout.ADDRESS,      // GByteArray* payload
            ValueLayout.JAVA_INT      // writeType
        ));

    // GLib main loop
    MH_G_MAIN_LOOP_NEW = BluezInCFfm.downcall("g_main_loop_new",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

    // Start running the event loop
    MH_G_MAIN_LOOP_RUN = BluezInCFfm.downcall("g_main_loop_run",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // Stop the running event loop
    MH_G_MAIN_LOOP_QUIT = BluezInCFfm.downcall("g_main_loop_quit",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    // Create an empty GbyteArray
    MH_G_BYTE_ARRAY_NEW = BluezInCFfm.downcall("g_byte_array_new",
        FunctionDescriptor.of(ValueLayout.ADDRESS));

    // Append data to GbyteArray 
    MH_G_BYTE_ARRAY_APPEND = BluezInCFfm.downcall("g_byte_array_append",
        FunctionDescriptor.of(
            ValueLayout.ADDRESS,      // returned GByteArray*
            ValueLayout.ADDRESS,      // existing array
            ValueLayout.ADDRESS,      // byte buffer
            ValueLayout.JAVA_INT      // number of bytes
        ));

    // Mark that native downcalls were initialized
    initialized = true;
    }
  }

  // ---------------------------------------------------------------------------//
  // ------------------------Internal state-------------------------------------// 
  // ---------------------------------------------------------------------------//

  /* 
   * Holds shared connection state used across the Bluetooth connection lifecycle
   */ 
  private static final class State {

    private State() {}
    
    // Native pointer to the connected Bluetooth device
    static volatile MemorySegment device = MemorySegment.NULL;
    
    // Native pointer to the active GLib main loop
    static volatile MemorySegment mainLoop = MemorySegment.NULL;

    // Arena owning upcall stubs and temporary C strings used while connected
    static volatile Arena arena; 

    // True when GATT services have been discovered
    static volatile boolean servicesReady;
    
    // True when the device connection is established
    static volatile boolean connected;

    static volatile Runnable onReady;            // fired when services resolved
    static volatile Runnable onConnected;        // optional callback when device is connected
    static volatile Consumer<byte[]> onNotify;   // callback receiving incoming BLE notification payloads
    static volatile BiConsumer<String, Throwable> onError;  // Callback for connection or runtime errors

    // Thread running the GLib main loop
    static volatile Thread loopThread;
  }

  // Values from BluezInC headers:
  // ConnectionState: DISCONNECTED=0, CONNECTED=1, CONNECTING=2, DISCONNECTING=3
  private static final int BINC_CONNECTED = 1;

  // WriteType: write without response for low-latency command delivery
  private static final int WITHOUT_RESPONSE = 1;

  /**
   * Called from native code (BluezInC) via FFM upcall stub when the Bluetooth connection state changes.
   * 
   * @param device a native pointer to the BLE device
   * @param state the new connection state value
   * @param errorPtr a native pointer to an error, or NULL if none
   */
  static void onConnectionStateChanged(MemorySegment device, int state, MemorySegment errorPtr) {
    
    // Called when the Bluetooth connection state changes
    if (state == BINC_CONNECTED) {
      
      // Update internal connection state
      State.connected = true;
      System.out.println("Connected.");
      
      // Get the registered onConnected callback
      Runnable cb = State.onConnected;
      
      // Notify the application that the connection is established
      if (cb != null) cb.run();
    } 
  }

  /**
   * Called from native code (BluezInC) via FFM upcall stub when Bluez has finished discovering GATT services.
   * 
   * @param device a native pointer to the BLE device
   */
  static void onServicesResolved(MemorySegment device) {
    
    // Mark that the device services are ready
    State.servicesReady = true;
    System.out.println("Services resolved.");

     // Get the registered onReady callback
    Runnable cb = State.onReady;
    
    // Notify the application that the device is ready
    if (cb != null) cb.run();
  }

  /** 
   * Reduce BluezInC log output
  */ 
  private static void quietBluezInc() {
    try {
      // Ensure native function handles are initialized
      initDowncallsIfNeeded();
     
      // Set BluezInC log level to WARN (hide debug/info logs)
      MH_LOG_SET_LEVEL.invokeExact(LOG_WARN); 

    } catch (Throwable t) {

      // If logging configuration fails, print a warning but continue
      System.err.println("[warn] could not configure BluezInC logging: " + t.getMessage());
    }
  }

// -----------------------------------------------------------------//
// -----------------------Write helpers-----------------------------//
// ----------------------------------------------------------------//

  /**
   *  Creates a native GByteArray from a Java byte array.
   * 
   * @param arena the memory arena used for native allocation
   * @param data the Java byte array to convert
   * @return a native pointer to the populated GByteArray
   */
  private static MemorySegment gByteArrayFromBytes(Arena arena, byte[] data) throws Throwable {
    
    // Create a new empty GByteArray (GLib structure)
    MemorySegment arr = (MemorySegment) MH_G_BYTE_ARRAY_NEW.invokeExact();

    // Allocate a native buffer for the Java byte array contents
    MemorySegment buf = arena.allocate(data.length, 1);
    
    // Copy bytes from the Java array into the native buffer
    for (int i = 0; i < data.length; i++) {
      buf.set(ValueLayout.JAVA_BYTE, i, data[i]);
    }

    // Append the buffer to the GByteArray (GLib copies the data internally)
    MemorySegment appended = (MemorySegment) MH_G_BYTE_ARRAY_APPEND.invokeExact(arr, buf, data.length);
   
    return appended; 
  }

  /**
   * Sends a raw command payload to the connected Anki Overdrive vehicle by writing to the Anki WRITE characteristic.
   * 
   * @param device a native pointer to the connected BLE device
   * @param payload the raw command bytes to send
   */
  private static void sendAnkiCommand(MemorySegment device, byte[] payload) throws Throwable {
    
    // Convert service UUID string to native C string
    MemorySegment serviceUuid = BluezInCFfm.cString(State.arena, ANKI_SERVICE_UUID);
    
    // Convert write characteristic UUID to native C string
    MemorySegment charUuid = BluezInCFfm.cString(State.arena, ANKI_WRITE_UUID);

    // Convert Java byte[] payload to GLib GByteArray
    MemorySegment byteArray = gByteArrayFromBytes(State.arena, payload);

    // Call native BlueZ function to write to the BLE characteristic
    int ok = (int) MH_DEVICE_WRITE_CHAR.invokeExact(
        device,
        serviceUuid,
        charUuid,
        byteArray,
        WITHOUT_RESPONSE
    );

    // Check if the write request was rejected by BlueZ
    if (ok == 0) {
      //gboolean false
      System.out.println("[write] request rejected (gboolean false)");
    }
  }

  // ---------------------------------------------------------------------------//
  //------------- Public entry points used by the Java API layer----------------//
  // ---------------------------------------------------------------------------//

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
  public static synchronized void connect( String address, Runnable onConnected, Runnable onReady, java.util.function.Consumer<byte[]> onNotify, java.util.function.BiConsumer<String, Throwable> onError ) {
  
    // Initialize native BlueZ access and required downcall handles
    quietBluezInc();
    NativeLibraries.loadBluezInc();
    initDowncallsIfNeeded();

    // If a previous loop is active, stop it first.
    if (State.arena != null || State.loopThread != null) {
      disconnect();
    }

    // Store user callbacks in shared state so native callbacks can access them
    State.onConnected = onConnected;
    State.onReady = onReady;
    State.onError = onError;

    // Run the complete setup and GLib event loop in one dedicated thread
    Thread t = new Thread(() -> {
      try {
        // Create a shared memory arena for native allocations
        State.arena = Arena.ofShared();
        Arena arena = State.arena;

        // Open a connection to the system D-Bus
        MemorySegment dbusConn = (MemorySegment) MH_G_BUS_GET_SYNC.invokeExact(
            BluezInCFfm.G_BUS_TYPE_SYSTEM, MemorySegment.NULL, MemorySegment.NULL);

        if (dbusConn == MemorySegment.NULL) {
          throw new IllegalStateException("DBus connection NULL");
        }

        // Get the default Bluetooth adapter
        MemorySegment adapter = (MemorySegment) MH_ADAPTER_GET_DEFAULT.invokeExact(dbusConn);
        if (adapter == MemorySegment.NULL) {
          throw new IllegalStateException("Adapter NULL");
        }

      try {
        // Resolve the target Bluetooth device by its MAC address
        MemorySegment addrC = BluezInCFfm.cString(arena, address);
        MemorySegment device = (MemorySegment) MH_ADAPTER_GET_DEVICE_BY_ADDRESS.invokeExact(adapter, addrC);
        if (device == MemorySegment.NULL) {
          throw new IllegalStateException("Device not found for address: " + address);
        }
        State.device = device;

        // Register the native callback for connection state changes
        FunctionDescriptor connCbDesc = FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS
        );
        MemorySegment connCbStub = LINKER.upcallStub(
            BluezInCFfm.mh(OverdriveConnectionFfm.class,"onConnectionStateChanged",
                MethodType.methodType(void.class, MemorySegment.class, int.class, MemorySegment.class)),
            connCbDesc,
            arena
        );
        MH_DEVICE_SET_CONN_STATE_CB.invokeExact(device, connCbStub);

        // Register the native callback for the "services resolved" event
        FunctionDescriptor servicesCbDesc = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS);
        MemorySegment servicesCbStub = LINKER.upcallStub(
            BluezInCFfm.mh(OverdriveConnectionFfm.class,"onServicesResolved",
                MethodType.methodType(void.class, MemorySegment.class)),
            servicesCbDesc,
            arena
        );
        MH_DEVICE_SET_SERVICES_RESOLVED_CB.invokeExact(device, servicesCbStub);

        // Initialize the GLib event loop
        MemorySegment mainLoop = (MemorySegment) MH_G_MAIN_LOOP_NEW.invokeExact(MemorySegment.NULL, 0);
        State.mainLoop = mainLoop;

        // Start the asynchronous Bluetooth connection attempt
        MH_DEVICE_CONNECT.invokeExact(device);

        // Enter the event loop so callbacks can be received and processed
        MH_G_MAIN_LOOP_RUN.invokeExact(mainLoop);

      } finally {
        // Release the adapter reference when finished
        try { MH_ADAPTER_FREE.invokeExact(adapter); } catch (Throwable ignored) {}
      }

      } catch (Throwable e) {
        // Loop errors to the registered error callback
        var err = State.onError;
        if (err != null) err.accept("connect/mainloop failed", e);
      }
    }, "binc-thread");

    // Run the loop thread as a daemon so it does not block JVM shutdown
    t.setDaemon(true);
    State.loopThread = t;
    t.start();
  }

  /**
   * Synchronous convenience wrapper around connect()
   * .
   * @param address the Bluetooth MAC address of the target device
   * @param timeoutMs maximum time to wait for services resolved
   */
  public static void connectBlocking(String address, long timeoutMs) {

    // Ensure clean slate by closing any previous Connection
    try { disconnect(); } catch (Throwable ignored) {}
   
    // Small delay to let the previous disconnect fully settle
    try { Thread.sleep(200); } catch (InterruptedException e) { 
      Thread.currentThread().interrupt(); 
    }

    final Object lock = new Object();
    final boolean[] ready = { false };
    final RuntimeException[] err = { null };

    connect(
      address,
      null,
      () -> { 
        synchronized (lock) {
          // Mark the connection as ready and wake up the waiting thread
          ready[0] = true;
          lock.notifyAll();
        }
      },
      null,
      (msg, t) -> { // onError
        synchronized (lock) {
          // Store the connection error and wake up the waiting thread
          err[0] = new RuntimeException(msg, t);
          lock.notifyAll();
        }
      }
    );
    
    // Calculate the timeout limit for the blocking wait
    long deadline = System.currentTimeMillis() + timeoutMs;

    synchronized (lock) {
      // Wait until the connection is ready, an error occurs, or the timeout is reached
      while (!ready[0] && err[0] == null) {
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0) break;
        try {
          // Block only for the remaining timeout duration
          lock.wait(remaining);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new RuntimeException("Interrupted while waiting for ready", e);
        }
      }
    }

    // Throw the connection error again if one occurred
    if (err[0] != null) throw err[0];
    
    // If the connection never became ready, disconnect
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
   
    if (payload == null || payload.length == 0) return; // Ignore empty or null commands

    // Ensure that the device is connected and the memory arena exists
    if (State.device == MemorySegment.NULL || State.arena == null) {
      throw new IllegalStateException("Not connected (device/arena missing)");
    }

    // Make sure the BLE services are ready
    if (!State.servicesReady) {
      throw new IllegalStateException("Services not resolved yet (wait for onReady)");
    }

    try {
      // Send the raw command payload to the connected vehicle
      sendAnkiCommand(State.device, payload);

    } catch (Throwable t) {
      
      // If an error occurs, notify the registered error callback
      BiConsumer<String, Throwable> err = State.onError;
      if (err != null) err.accept("write failed", t);
    
    }
  }


  /** 
   * Stops the GLib main loop, disconnects the BLE device and releases native resources 
  */ 
  public static synchronized void disconnect() {

    // Stop notifications first (prevents callbacks keeping the link active)
    try { stopReadNotifications(); } catch (Throwable ignored) {}

    try {

      // Ask BlueZ/BluezInC to disconnect the device
      if (State.device != MemorySegment.NULL && MH_DEVICE_DISCONNECT != null) {
        MH_DEVICE_DISCONNECT.invokeExact(State.device);
      }
    } catch (Throwable t) {
      
      // Print the error Message
      System.err.println("[warn] device_disconnect failed: " + t.getMessage());
    }

    // Quit GLib main loop
    try {
      if (State.mainLoop != MemorySegment.NULL) {
        MH_G_MAIN_LOOP_QUIT.invokeExact(State.mainLoop);
      }
    } catch (Throwable ignored) {}

    // Give BlueZ a short moment
    try { Thread.sleep(200); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }

    // Close arena (invalidates upcall stubs)
    try {
      if (State.arena != null) {
        State.arena.close();
      }
    } catch (Throwable ignored) {}

    // Reset states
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
    * 
    * @param onNotify the callback receiving incoming notification payloads as byte arrays
    */
  public static void startReadNotifications(java.util.function.Consumer<byte[]> onNotify) {
    if (State.device == MemorySegment.NULL) {
      throw new IllegalStateException("Device not connected");
    }
    OverdriveNotificationsFfm.startAnkiReadNotifications(State.device, onNotify);
  }

  /**
   * Stops active BLE notifications.
   */
  public static void stopReadNotifications() {
    OverdriveNotificationsFfm.stopNotifications();
  }

}