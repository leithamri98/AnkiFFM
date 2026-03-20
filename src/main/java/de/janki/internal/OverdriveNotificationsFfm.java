package de.janki.internal;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.function.Consumer;

import static java.lang.foreign.ValueLayout.*;

/**
 * Native "Read/Notify" for Anki Overdrive via BluezInC + Java FFM.
 *
 * Uses:
 * - binc_device_set_notify_char_cb
 * - binc_device_get_characteristic
 * - binc_characteristic_start_notify
 *
 * Callback signature (BluezInC README):
 *   void on_notify(Device *device, Characteristic *characteristic, GByteArray *byteArray)
 */
public final class OverdriveNotificationsFfm {

  private static final String ANKI_SERVICE_UUID = "be15beef-6186-407e-8381-0bd89c4d8df4";
  private static final String ANKI_READ_UUID    = "be15bee0-6186-407e-8381-0bd89c4d8df4";

  private static final Linker LINKER = BluezInCFfm.LINKER;

  private static volatile boolean initialized;

  private static MethodHandle MH_DEVICE_SET_NOTIFY_CHAR_CB;
  private static MethodHandle MH_DEVICE_GET_CHARACTERISTIC;
  private static MethodHandle MH_CHARACTERISTIC_START_NOTIFY;

  // GByteArray layout: { guint8* data; guint len; }  (glib docs)
  // On 64-bit: pointer(8) + len(4) + padding(4) => 16 bytes.
  private static final MemoryLayout G_BYTE_ARRAY_LAYOUT =
      MemoryLayout.structLayout(
          ADDRESS.withName("data"),
          JAVA_INT.withName("len"),
          MemoryLayout.paddingLayout(4)
      );

  /**
   * Initializes all required native downcall handles. 
   */    
  private static void initDowncallsIfNeeded() {
    if (initialized) return;
    synchronized (OverdriveNotificationsFfm.class) {
      if (initialized) return;

      // BluezInC: set notify callback
      MH_DEVICE_SET_NOTIFY_CHAR_CB = BluezInCFfm.downcall(
          "binc_device_set_notify_char_cb",
          FunctionDescriptor.ofVoid(ADDRESS, ADDRESS)
      );

      // BluezInC: get characteristic by UUIDs
      MH_DEVICE_GET_CHARACTERISTIC = BluezInCFfm.downcall(
          "binc_device_get_characteristic",
          FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS)
      );

      // BluezInC: start notifications
      MH_CHARACTERISTIC_START_NOTIFY = BluezInCFfm.downcall(
          "binc_characteristic_start_notify",
          FunctionDescriptor.ofVoid(ADDRESS)
      );

      initialized = true;
    }
  }

  private OverdriveNotificationsFfm() {}

  // ---------- callback plumbing ----------
  private static final class State {
    static volatile Consumer<byte[]> onNotify;
    static volatile Arena arena; // arena that owns the upcall stub
  }

  /**
   * Called from native code (BluezInC) via FFM upcall stub when a
   * BLE notification arrives on the Anki READ characteristic.
   * 
   * @param device a native pointer to the connected BLE device
   * @param characteristic a native pointer to the notifying characteristic
   * @param gByteArrayPtr  a native pointer to the  GByteArray containing the notification payload
   */
   static void onNotify(MemorySegment device, MemorySegment characteristic, MemorySegment gByteArrayPtr) {
    Consumer<byte[]> cb = State.onNotify;
    if (cb == null) return;
    if (gByteArrayPtr == MemorySegment.NULL) return;

    try {
      MemorySegment gba = gByteArrayPtr.reinterpret(G_BYTE_ARRAY_LAYOUT.byteSize());
      MemorySegment dataPtr = gba.get(ADDRESS, 0);
      int len = gba.get(JAVA_INT, ADDRESS.byteSize()); // offset after pointer

      if (dataPtr == MemorySegment.NULL || len <= 0) return;

      byte[] out = new byte[len];
      MemorySegment data = dataPtr.reinterpret(len);
      for (int i = 0; i < len; i++) {
        out[i] = data.get(JAVA_BYTE, i);
      }
      cb.accept(out);
    } catch (Throwable t) {
      // keep callback resilient; don't crash GLib loop thread
      System.err.println("[notify] decode failed: " + t.getMessage());
    }
  }

  /**
   * Start notifications on Anki READ characteristic.
   *
   * @param device   connected Bluetooth device
   * @param onNotify callback for incoming notification payloads
   */
  public static synchronized void startAnkiReadNotifications( MemorySegment device, Consumer<byte[]> onNotify) {
    // Ensure a valid device handle is provided
    if (device == MemorySegment.NULL) {
      throw new IllegalStateException("device is NULL");
    }

    // Load native BluezInC library and initialize downcalls
    NativeLibraries.loadBluezInc();
    initDowncallsIfNeeded();

    // Remove any existing notification callback before registering a new one
    stopNotifications(); 

    // Store application callback and create arena for native stub
    State.onNotify = onNotify;
    State.arena = Arena.ofShared();

    try {
      // Define native callback signature 
      FunctionDescriptor notifyDesc = FunctionDescriptor.ofVoid(
          ADDRESS, // Device*
          ADDRESS, // Characteristic*
          ADDRESS  // GByteArray*
      );

      MemorySegment notifyStub = LINKER.upcallStub(
         BluezInCFfm.mh(
    OverdriveNotificationsFfm.class,
    "onNotify",
          MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)
          ),
          notifyDesc,
          State.arena
      );

      // Create upcall stub so native code can call the Java callback
      MH_DEVICE_SET_NOTIFY_CHAR_CB.invokeExact(device, notifyStub);

      // Convert UUID strings to native C strings
      MemorySegment svc = BluezInCFfm.cString(State.arena, ANKI_SERVICE_UUID);
      MemorySegment chr = BluezInCFfm.cString(State.arena, ANKI_READ_UUID);


      // Resolve the READ characteristic from the device
      MemorySegment characteristic = (MemorySegment) MH_DEVICE_GET_CHARACTERISTIC.invokeExact(device, svc, chr);
      if (characteristic == MemorySegment.NULL) {
        throw new IllegalStateException("READ characteristic not found (UUID be15bee0...)");
      }

      MH_CHARACTERISTIC_START_NOTIFY.invokeExact(characteristic);

    } catch (Throwable t) {

      // Clean up notification resources on failure
      stopNotifications();
      throw new RuntimeException("start notifications failed", t);
    }
  }

  /**
   * Stops active BLE notifications and releases all associated native ressources.
   */
  public static synchronized void stopNotifications() {
    try {
      
      // Close arena to invalidate native callback stub
      if (State.arena != null) {
        State.arena.close(); // invalidates stub
      }
    } catch (Throwable ignored) {}

    // Clear notification state
    State.arena = null;
    State.onNotify = null;
  }
}