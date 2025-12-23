package de.janki.internal;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Byte-level protocol utilities for the Anki Overdrive BLE protocol.
 *
 * This class is intentionally independent of Bluetooth, BluezInC and FFM.
 * It contains only:
 * - construction of command payloads sent to the vehicle (controller -> vehicle)
 * - incremental parsing of notification frames received from the vehicle (vehicle -> controller)
 * - small helpers for endian conversion and debugging
 *
 * Message framing used by Anki notifications:
 *   [size][msg_id][payload...]
 * where {@code size} counts the bytes of (msg_id + payload).
 */
public final class OverdriveCommands {

  private OverdriveCommands() {

  }

  //Write commands (controller -> vehicle) 

  //builds the command enabling SDK mode on the vehicle.
  //SDK mode must be enabled before drive commands are accepted.
  //[0x03, 0x90, 0x01, 0x01]
  public static byte[] sdkModeEnable() {
    return new byte[] { 0x03, (byte) 0x90, 0x01, 0x01 };
  }

  //builds a "set speed" command 
  //Frame : [0x05, 0x24, speedLE(2), accelLE(2)]
  public static byte[] setSpeed(int speed, int accel) {
    return new byte[] {
        0x05, 0x24,
        (byte) (speed & 0xFF), (byte) ((speed >>> 8) & 0xFF),
        (byte) (accel & 0xFF), (byte) ((accel >>> 8) & 0xFF)
    };
  }

  //--------------------------------------------------------------
  // --- receive/parse (vehicle -> controller) ---
  //--------------------------------------------------------------

  //parsed message emitted by feedNotify()
  public record AnkiMsg(int msgId, byte[] payload) {}

  // simple incremental parser state to handle BLE notification fragmentation
  private static byte[] stash = new byte[0];

  // Feed raw notification bytes. Emits one or more parsed messages:
  public static void feedNotify(byte[] incoming, Consumer<AnkiMsg> out) {
    if (incoming == null || incoming.length == 0) return;
    if (out == null) return;

    // Combine previous incomplete bytes ("stash") with new incoming bytes.
    byte[] buf = new byte[stash.length + incoming.length];
    System.arraycopy(stash, 0, buf, 0, stash.length);
    System.arraycopy(incoming, 0, buf, stash.length, incoming.length);

    int i = 0;
    while (true) {
       // Need at least 1 byte for the size field.
      if (buf.length - i < 1) break;

      int size = buf[i] & 0xFF;
      if (size < 1) {
        // Invalid frame size, skip one byte to resynchronize.
        i += 1; continue; 
      }

      int totalLen = 1 + size;                   // size byte + (msgId + payload) 
      if (buf.length - i < totalLen) break;      // incomplete frame
 
      int msgId = buf[i + 1] & 0xFF;
      int payloadLen = size - 1;

      byte[] payload = (payloadLen == 0)
          ? new byte[0]
          : Arrays.copyOfRange(buf, i + 2, i + 2 + payloadLen);

      out.accept(new AnkiMsg(msgId, payload));
      i += totalLen;
    }

    // keeps remaining incomplete bytes for the next notification chunk.
    stash = Arrays.copyOfRange(buf, i, buf.length);
  }

  // resets the incremental parser state
  public static void resetParser() {
    stash = new byte[0];
  }

  //read an unsigned 16-bit little-endian value from two bytes
  public static int u16le(byte lo, byte hi) {
    return (lo & 0xFF) | ((hi & 0xFF) << 8);
  }

  // Request battery level
  // Expected response message id: 0x1B (payload[0] = percentage)
  public static byte[] batteryLevelRequest() {
    return new byte[] { 0x01, 0x1A };
  }

}