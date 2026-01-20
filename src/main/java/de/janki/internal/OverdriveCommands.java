package de.janki.internal;

import java.util.Arrays;
import java.util.function.Consumer;

import de.janki.api.TrackPosition;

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

  private OverdriveCommands() {}


   //--------------------------------------------------------------
  // --- Write commands (controller -> vehicle)  ---
  //--------------------------------------------------------------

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

  // --- lane change ---
  // Frame (size=11): [0x0B, 0x25, speed(u16le), accel(u16le), offset(float le), hop_intent, tag]
  public static byte[] changeLane(short speed, short accel, float offsetMm) {
    byte[] off = f32le(offsetMm);
    return new byte[] {
      0x0B, (byte) 0x25,
      (byte) (speed & 0xFF), (byte) ((speed >>> 8) & 0xFF),
      (byte) (accel & 0xFF), (byte) ((accel >>> 8) & 0xFF),
      off[0], off[1], off[2], off[3],
      0x00, // hop_intent
      0x00  // tag
    };
  }

  // --- lane calibration (must be sent once before lane change) ---
  // Common protocol id for SET_OFFSET_FROM_ROAD_CENTER is 0x2C.
  // If it doesn't work, we can adjust later.
  public static byte[] setOffsetFromRoadCenter(float offsetMm) {
    final byte SET_OFFSET_FROM_ROAD_CENTER = (byte) 0x2C;
    byte[] off = f32le(offsetMm);
    return new byte[] { 0x05, SET_OFFSET_FROM_ROAD_CENTER, off[0], off[1], off[2], off[3] };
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

  public static int u8(byte b) {
    return b & 0xFF;
  }

  /**
  * Speed echo frame:
  * msgId 0x36, payload length >= 4, first two bytes = speed (u16le).
  */
  public static Integer tryDecodeSpeedEcho(int msgId, byte[] payload) {
    if (msgId != 0x36 || payload == null || payload.length < 2) return null;
    return u16le(payload[0], payload[1]); 
  }

  /**
  * Attempts to decode a track position message sent by the vehicle.
  * Track position frames (observed msg ids 0x27 and 0x29).
  * We currently decode these as:
  *   payload[0]  -> locationId (unsigned)
  *   payload[1]  -> roadPieceId (unsigned)
  *   payload[6]  -> offset (low byte, little-endian)
  *   payload[7]  -> offset (high byte, little-endian)
  *
  */
public static TrackPosition tryDecodeTrackPosition(int msgId, byte[] p) {
  if ((msgId != 0x27 && msgId != 0x29) || p == null || p.length < 8) return null;

  int locationId  = u8(p[0]);
  int roadPieceId = u8(p[1]);
  int offset      = u16le(p[6], p[7]);

  if (roadPieceId == 0 && locationId == 0 && (offset == 0xFFFF || offset == 0)) return null;
  return new TrackPosition(roadPieceId, locationId, offset);
}

  // Decodes a signed 16-bit integer from little-endian byte order.
  public static int i16le(byte lo, byte hi) {
    return (short) u16le(lo, hi);
  }
  // Decodes an unsigned 32-bit integer from little-endian byte order.
  public static long u32le(byte b0, byte b1, byte b2, byte b3) {
    return ((long)(b0 & 0xFF)) |
         ((long)(b1 & 0xFF) << 8) |
         ((long)(b2 & 0xFF) << 16) |
         ((long)(b3 & 0xFF) << 24);
  }

  // Converts a byte array into a human-readable hexadecimal string.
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

  /**
 * Encodes a 32-bit floating-point value into little-endian byte order.
 *
 * The float is converted to its IEEE 754 bit representation and then
 * split into four bytes (least significant byte first).
 */
  private static byte[] f32le(float f) {
    int bits = Float.floatToIntBits(f);
    return new byte[] {
      (byte) (bits & 0xFF),
      (byte) ((bits >>> 8) & 0xFF),
      (byte) ((bits >>> 16) & 0xFF),
      (byte) ((bits >>> 24) & 0xFF)
    };
  }

  // Cancel an active lane change
  // Frame: [0x01, 0x26]
  public static byte[] cancelLaneChange() {
    return new byte[] { 0x01, 0x26 };
  }

  /**
 * Builds a ping request frame.
 * Used to check if the vehicle is still responsive.
 */
  public static byte[] pingRequest() {
    return new byte[] { 0x01, 0x16 };
  }

  // SET_LIGHTS (0x1D)
  // Frame: [0x02, 0x1D, mask]
  public static byte[] setLightsMask(int mask) {
    return new byte[] {
      0x02, (byte) 0x1D,
      (byte) (mask & 0xFF)
    };
  }

  // Light identifiers used in the SET_LIGHTS (0x1D) message.
  // These constants define the bit positions for the individual light groups
  // in the light_mask byte, as specified in protocol.h.
  public static final int LIGHT_HEADLIGHTS  = 0;
  public static final int LIGHT_BRAKELIGHTS = 1;
  public static final int LIGHT_FRONTLIGHTS = 2;
  public static final int LIGHT_ENGINE      = 3;

  //Sets or clears a single bit in the given bit mask.
  private static int setBit(int mask, int bit, boolean on) {
    return on ? (mask | (1 << bit)) : (mask & ~(1 << bit));
  }

  /**
   * builds the light_mask byte:
   * - bits 0..3: valid flags
   * - bits 4..7: values
   */
  public static int buildSimpleLightMask(boolean headlights, boolean brakelights, boolean frontlights, boolean engine) {

    int m = 0;

    // mark all four lights as "valid"
    m = setBit(m, LIGHT_HEADLIGHTS,  true);
    m = setBit(m, LIGHT_BRAKELIGHTS, true);
    m = setBit(m, LIGHT_FRONTLIGHTS, true);
    m = setBit(m, LIGHT_ENGINE,      true);

    // set their values in bits 4..7
    m = setBit(m, 4 + LIGHT_HEADLIGHTS,  headlights);
    m = setBit(m, 4 + LIGHT_BRAKELIGHTS, brakelights);
    m = setBit(m, 4 + LIGHT_FRONTLIGHTS, frontlights);
    m = setBit(m, 4 + LIGHT_ENGINE,      engine);

    return m & 0xFF;
  }


  // TURN (0x32)
  // Frame: [0x03, 0x32, type, trigger]
  // size counts (msgId + payload) = 1 + 2 = 3
  public static final int TURN_NONE       = 0;
  public static final int TURN_LEFT       = 1;
  public static final int TURN_RIGHT      = 2;
  public static final int TURN_UTURN      = 3;
  public static final int TURN_UTURN_JUMP = 4;

  public static final int TRIGGER_IMMEDIATE    = 0;
  public static final int TRIGGER_INTERSECTION = 1;

  // Generic turn message builder.
  public static byte[] turn(int type, int trigger) {
    return new byte[] {
      0x03, (byte) 0x32,
      (byte) (type & 0xFF),
      (byte) (trigger & 0xFF)
    };
  }

  /** 180° turn (U-turn). Triggered immediately. */
  public static byte[] turn180Immediate() {
    return turn(TURN_UTURN, TRIGGER_IMMEDIATE);
  }

  /** 180° turn (U-turn). Triggered at the next intersection. */
  public static byte[] turn180AtNextIntersection() {
    return turn(TURN_UTURN, TRIGGER_INTERSECTION);
  }

  // Battery level request (0x1A)
  // Frame: [0x01, 0x1A]
  public static byte[] batteryLevelRequest() {
    return new byte[] { 0x01, (byte) 0x1A };
  }
 
    /**
   * Battery level response:
   * msgId = 0x1B, payload = uint16 battery_level (little-endian)
   *
   * Returns the raw battery value or null if the frame does not match.
   */
  public static Integer tryDecodeBatteryLevel(int msgId, byte[] payload) {
    if (msgId != 0x1B || payload == null || payload.length < 2) return null;
    return u16le(payload[0], payload[1]);
  }

  // Version request (0x18)
  // Frame: [0x01, 0x18]
  public static byte[] versionRequest() {
    return new byte[] { 0x01, (byte) 0x18 };
  }

  /**
   * Version response (0x19).
   * Payload: uint16 version (little-endian).
   */
  public static Integer tryDecodeVersion(int msgId, byte[] payload) {
    if (msgId != 0x19 || payload == null || payload.length < 2) return null;
    return u16le(payload[0], payload[1]);
  }

}