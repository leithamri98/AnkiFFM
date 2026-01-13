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

  public static int i16le(byte lo, byte hi) {
  return (short) u16le(lo, hi);
}

public static long u32le(byte b0, byte b1, byte b2, byte b3) {
  return ((long)(b0 & 0xFF)) |
         ((long)(b1 & 0xFF) << 8) |
         ((long)(b2 & 0xFF) << 16) |
         ((long)(b3 & 0xFF) << 24);
}

  // Request battery level
  // Expected response message id: 0x1B (payload[0] = percentage)
  public static byte[] batteryLevelRequest() {
    return new byte[] { 0x01, 0x1A };
  }

  public static String hex(byte[] data) {
  if (data == null) return "";
  StringBuilder sb = new StringBuilder(data.length * 3);
  for (byte b : data) sb.append(String.format("%02X ", b));
  return sb.toString().trim();
}

/**
 * Builds a generic 1-byte request frame: [size=0x01, msgId]
 * Useful for probing unknown request IDs during reverse engineering.
 */
public static byte[] oneByteRequest(int msgId) {
  return new byte[] { 0x01, (byte) (msgId & 0xFF) };
}

public static boolean isPositionFrame(int msgId) {
  return msgId == 0x27;
}

/**
 * Decodes a track position from the payload of msgId 0x27 / 0x29.
 *
 * Observed format (from live captures):
 * - roadPieceId = payload[1] (unsigned)
 * - locationId  = payload[0] (unsigned)
 * - offset      = little-endian uint16 at payload[6..7]
 *
 * This matches stable values in our tests (roadPieceId sequence and offset range).
 */
public static int decodeRoadPieceId(byte[] p) {
  return (p.length > 1) ? (p[1] & 0xFF) : -1;
}

public static int decodeLocationId(byte[] p) {
  return (p.length > 0) ? (p[0] & 0xFF) : -1;
}

public static int decodeOffset(byte[] p) {
  // observed: p[6]=low, p[7]=high
  if (p.length > 7) return u16le(p[6], p[7]);
  return -1;
}

}