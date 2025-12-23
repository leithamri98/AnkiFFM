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
public final class BincReadFfm {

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

  private static void initDowncallsIfNeeded() {
    if (initialized) return;
    synchronized (BincReadFfm.class) {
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

  private BincReadFfm() {}

  // ---------- callback plumbing ----------
  private static final class State {
    static volatile Consumer<byte[]> onNotify;
    static volatile Arena arena; // arena that owns the upcall stub
  }

  /**
   * BluezInC notify callback:
   *   void on_notify(Device*, Characteristic*, GByteArray*)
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
   * REQUIREMENTS:
   * - device must already be connected and services resolved
   * - GLib main loop must be running (you already do this in BincOverdriveFfm)
   */
  public static synchronized void startAnkiReadNotifications(
      MemorySegment device,
      Consumer<byte[]> onNotify
  ) {
    if (device == MemorySegment.NULL) {
      throw new IllegalStateException("device is NULL");
    }

    NativeLibraries.loadBluezInc();
    initDowncallsIfNeeded();

    // we allocate callback stub in its own arena, so it stays valid
    // until stopNotifications() closes it.
    stopNotifications(); // avoid duplicate stubs/leaks

    State.onNotify = onNotify;
    State.arena = Arena.ofShared();

    try {
      // 1) create upcall stub
      FunctionDescriptor notifyDesc = FunctionDescriptor.ofVoid(
          ADDRESS, // Device*
          ADDRESS, // Characteristic*
          ADDRESS  // GByteArray*
      );

      MemorySegment notifyStub = LINKER.upcallStub(
         BluezInCFfm.mh(
    BincReadFfm.class,
    "onNotify",
          MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)
          ),
          notifyDesc,
          State.arena
      );

      // 2) register callback with device
      MH_DEVICE_SET_NOTIFY_CHAR_CB.invokeExact(device, notifyStub);

      // 3) get READ characteristic and start notify
      MemorySegment svc = BluezInCFfm.cString(State.arena, ANKI_SERVICE_UUID);
      MemorySegment chr = BluezInCFfm.cString(State.arena, ANKI_READ_UUID);

      MemorySegment characteristic = (MemorySegment) MH_DEVICE_GET_CHARACTERISTIC.invokeExact(device, svc, chr);
      if (characteristic == MemorySegment.NULL) {
        throw new IllegalStateException("READ characteristic not found (UUID be15bee0...)");
      }

      MH_CHARACTERISTIC_START_NOTIFY.invokeExact(characteristic);

    } catch (Throwable t) {
      stopNotifications();
      throw new RuntimeException("start notifications failed", t);
    }
  }

  public static synchronized void stopNotifications() {
    try {
      if (State.arena != null) {
        State.arena.close(); // invalidates stub
      }
    } catch (Throwable ignored) {}

    State.arena = null;
    State.onNotify = null;
  }
}