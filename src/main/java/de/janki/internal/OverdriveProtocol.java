package de.janki.internal;

import java.util.Arrays;
import java.util.function.Consumer;

import de.janki.api.LightConfig;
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
 */
public final class OverdriveProtocol {

  /** Private Constructor */
  private OverdriveProtocol() {}


   //--------------------------------------------------------------
  // --- Write commands (controller -> vehicle)  ----------------
  //--------------------------------------------------------------

  /**
   * builds the command enabling SDK mode on the vehicle.
   * SDK mode must be enabled before drive commands are accepted.
   * [0x03, 0x90, 0x01, 0x01]
   * 
   * @return the encoded SDK mode enable frame as a byte array
   */
  public static byte[] sdkModeEnable() {
    return new byte[] { 0x03, (byte) 0x90, 0x01, 0x01 };
  }

  /**
   * builds a "set speed" command 
   * [0x05, 0x24, speedLE(2), accelLE(2)]
   * 
   * @param speed the target speed in millimetres per second (mm/s)
   * @param accel the acceleration in millimetres per second squared (mm/s²)
   * @return the encoded set speed frame as a byte array
   */
  public static byte[] setSpeed(int speed, int accel) {
    return new byte[] {
        0x05, 0x24,
        (byte) (speed & 0xFF), (byte) ((speed >>> 8) & 0xFF),
        (byte) (accel & 0xFF), (byte) ((accel >>> 8) & 0xFF)
    };
  }

  /**
   * Builds a change lane command frame (message ID: 0x25).
   * 
   * @param speed horizontal speed during lane change (mm/s)
   * @param accel horizontal acceleration during lane change (mm/s²)
   * @param offsetMm target offset from road center in millimetres
   * @return the encoded lane change frame as a byte array
   */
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

  /**
   * Builds a set offset from road center frame (message ID :0x25).
   * 
   * @param offsetMm the offset from the road center in millimetres
   * @return the encoded offset frame as a byte array
   */
  public static byte[] setOffsetFromRoadCenter(float offsetMm) {
    final byte SET_OFFSET_FROM_ROAD_CENTER = (byte) 0x2C;
    byte[] off = f32le(offsetMm);
    return new byte[] { 0x05, SET_OFFSET_FROM_ROAD_CENTER, off[0], off[1], off[2], off[3] };
  }

   /** 
  * Cancel an active lane change (message ID: 0x26)
  * 
  * @return the encoded cancel lane change frame as a byte array
  */ 
  public static byte[] cancelLaneChange() {
    return new byte[] { 0x01, 0x26 };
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

  /**
   * Builds a generic turn command frame (message ID: 0x32).
   * 
   * @param type the turn type TURN_* constants
   * @param trigger the turn trigger  TRIGGER_* constants)
   * @return the encoded turn frame as a byte array
   */
  public static byte[] turn(int type, int trigger) {
    return new byte[] {
      0x03, (byte) 0x32,
      (byte) (type & 0xFF),
      (byte) (trigger & 0xFF)
    };
  }

  /**
   * Builds a 180° U-turn frame triggered immediately (message ID: 0x32)
   * The vehicle must be moving for this command to take effect.
   *
   * @return the encoded U-turn frame as a byte array
   */
  public static byte[] turn180Immediate() {
    return turn(TURN_UTURN, TRIGGER_IMMEDIATE);
  }

  /**
   * Builds a 180° U-turn frame triggered at the next intersection (message ID: 0x32)
   *
   * @return the encoded U-turn frame as a byte array
   */
  public static byte[] turn180AtNextIntersection() {
    return turn(TURN_UTURN, TRIGGER_INTERSECTION);
  }

  public static final int TRACK_MATERIAL_PLASTIC = 0;
  public static final int TRACK_MATERIAL_VINYL   = 1;
  public static final int SUPERCODE_NONE         = 0;
  public static final int SUPERCODE_BOOST_JUMP   = 1;

  /**
 * Builds a set config params frame (message ID :0x45).
 *
 * <p>Specifies how the vehicle should parse track supercodes and
 * which material the track is made of. This message is experimental
 * and may change in future firmware versions.</p>
 *
 * @param superCodeParseMask mask specifying which supercodes to parse.
 * @param trackMaterial      the track surface material.
 * @return the encoded command frame as a byte array
 */
  public static byte[] setConfigParams(int superCodeParseMask, int trackMaterial) {
      return new byte[] {
          0x03, (byte) 0x45,
          (byte) (superCodeParseMask & 0xFF),
          (byte) (trackMaterial & 0xFF)
      };
  }

  /**
   * Builds a disconnect request frame (message ID: 0x0D).
   * Sending this is a more reliable way to disconnect compared to
   * closing the BLE connection from the central side.
   * Frame: [0x01, 0x0D]
   * 
   * @return the encodes disconnect frame as a byte array
   */
  public static byte[] disconnect() {
      return new byte[] { 0x01, 0x0D };
  }

  //------------------------------------------------------//
  //-----------------Lights Comands ----------------------//
  //------------------------------------------------------//

  /**
   * Builds a lights pattern frame (message ID: 0x33).
   * <p>This command allows fine-grained control of the vehicle's RGB
   * light channels using various visual effects. Up to 3 channel
   * configurations can be included in a single frame.</p>
   * 
   * @param configs array of LightConfig objects, maximum 3 entries.
   * @return the encoded lights pattern frame as a byte array, or an empty array if configs is null or empty
   */
  public static byte[] lightsPattern(LightConfig[] configs) {
    if (configs == null || configs.length == 0) return new byte[0];
    int count = Math.min(configs.length, 3);

    // size = 1 (msg_id) + 1 (channel_count) + count * 5
    int size = 1 + 1 + count * 5;
    byte[] frame = new byte[1 + size];
    frame[0] = (byte) size;
    frame[1] = (byte) 0x33;
    frame[2] = (byte) count;

    for (int i = 0; i < count; i++) {
        int base = 3 + i * 5;
        LightConfig c = configs[i];
        frame[base]     = (byte) (c.channel() & 0xFF);
        frame[base + 1] = (byte) (c.effect()  & 0xFF);
        frame[base + 2] = (byte) (c.start()   & 0xFF);
        frame[base + 3] = (byte) (c.end()     & 0xFF);
        // protocol expects cycles_per_10_sec = cyclesPerMin / 6
        frame[base + 4] = (byte) ((c.cyclesPerMin() / 6) & 0xFF);
    }
    return frame;
  }

    // SET_LIGHTS (0x1D)
  // Frame: [0x02, 0x1D, mask]
  public static byte[] setLightsMask(int mask) {
    return new byte[] {
      0x02, (byte) 0x1D,
      (byte) (mask & 0xFF)
    };
  }

  /**  
   * Light identifiers used in the SET_LIGHTS (0x1D) message.
   * These constants define the bit positions for the individual light groups
   * in the light_mask byte, as specified in protocol.h.
   */
  public static final int LIGHT_HEADLIGHTS  = 0;
  public static final int LIGHT_BRAKELIGHTS = 1;
  public static final int LIGHT_FRONTLIGHTS = 2;
  public static final int LIGHT_ENGINE      = 3;

  /**
   * Controls the vehicle lights using the simple SET_LIGHTS command (message ID :0x1D).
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

  //--------------------------------------------------------------//
  // --- receive/parse/decode (vehicle -> controller) ------------//
  //--------------------------------------------------------------//

  /**
   * parsed message emitted by feedNotify()
   * 
   * @param msgId the message ID byte
   * @param the message payload bytes
   */
  public record AnkiMsg(int msgId, byte[] payload) {}

  // simple incremental parser state to handle BLE notification fragmentation
  private static byte[] stash = new byte[0];

  /**
   * Feeds raw BLE notification bytes into the incremental frame parser
   * 
   * @param incoming the raw notification bytes received from the vehicle
   * @param out the consumer receiving each fully parsed
   */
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

  /** resets the incremental parser state */
  public static void resetParser() {
    stash = new byte[0];
  }

  /**
  * Speed echo frame:
  * msgId 0x36, payload length >= 4, first two bytes = speed (u16le).
  * @param msgId   the message ID to check
  * @param payload the payload bytes
  * @return the confirmed speed in mm/s, or null if the message does not match the payload is too short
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
  * @param msgId the message ID to check
  * @param p     the payload bytes
  * @return a decoded TrackPosition, or null if the message does not match or the payload is too short
  */
public static TrackPosition tryDecodeTrackPosition(int msgId, byte[] p) {
  if ((msgId != 0x27 && msgId != 0x29) || p == null || p.length < 8) return null;

  int locationId  = u8(p[0]);
  int roadPieceId = u8(p[1]);
  int offset      = u16le(p[6], p[7]);

  if (roadPieceId == 0 && locationId == 0 && (offset == 0xFFFF || offset == 0)) return null;
  return new TrackPosition(roadPieceId, locationId, offset);
}

  /**
 * Builds a ping request frame.
 * Used to check if the vehicle is s
 * 
 * @return the encodes ping request frame as a byte array
 */
  public static byte[] pingRequest() {
    return new byte[] { 0x01, 0x16 };
  }

  /**
   * Builds a battery level request frame.
   * Frame : [0x0x1, 0x1A
   * 
   * @return the encoded battery level request frame as a byte array
   */
  public static byte[] batteryLevelRequest() {
    return new byte[] { 0x01, (byte) 0x1A };
  }
 
    /**
   * Battery level response:
   * msgId = 0x1B, payload = uint16 battery_level (little-endian)
   * the raw battery value or null if the frame does not match.
   * 
   * @param msgId   the message ID to check
   * @param payload the payload bytes
   * @return the raw battery level value, or null if the message does not match or the payload is too short
   */
  public static Integer tryDecodeBatteryLevel(int msgId, byte[] payload) {
    if (msgId != 0x1B || payload == null || payload.length < 2) return null;
    return u16le(payload[0], payload[1]);
  }

  /**
   * Builds a version request frame
   * Frame : [0x01, 0x18]
   * 
   * @return the encoded version request frame as a byte array
   */
  public static byte[] versionRequest() {
    return new byte[] { 0x01, (byte) 0x18 };
  }

  /**
   * Version response (0x19).
   * Payload: uint16 version (little-endian).
   * 
   * @param msgId   the message ID to check
   * @param payload the payload bytes
   * @return the firmware version as an unsigned 16-bit integer, or null if the message does not match
   *       
   */
  public static Integer tryDecodeVersion(int msgId, byte[] payload) {
    if (msgId != 0x19 || payload == null || payload.length < 2) return null;
    return u16le(payload[0], payload[1]);
  }

  /**
   * Return true id the message indicates that the vehicle has
   * lost track of its position on the track (message ID: 0x2B)
   * @param msgId the message ID to check
   * @return true if the vehicle is delocalized, false otherwise
   */
  public static boolean isVehicleDelocalized(int msgId) {
    return msgId == 0x2B;
  }

  /**
   * Attempts to decode an offset from road center update(message ID : 0x2D).
   * <p>This message is sent automatically by the vehicle after a lane change
   * or after setOffsetFromRoadCenter() is called. 
   * It confirms the vehicle's current lateral position relative to the road center.</p>
   * 
   * @param msgId the message ID to check
   * @param p the payload bytes
   * @return the offset from road center in millimetres, or null if the message does not match
   */
  public static Float tryDecodeOffsetUpdate(int msgId, byte[] p) {
    if (msgId != 0x2D || p == null || p.length < 4) return null;
    int bits = (p[0] & 0xFF)
             | ((p[1] & 0xFF) << 8)
             | ((p[2] & 0xFF) << 16)
             | ((p[3] & 0xFF) << 24);
    return Float.intBitsToFloat(bits);
  }

  //---------------------------------------------------//
  //----------------- Helper functions-----------------//
  //---------------------------------------------------//

  /**
   * Decodes a signed 16-bit integer from little-endian byte order.
   * 
   * @param lo the low byte
   * @param hi the high byte
   * @return the signed 16-bit value as an int
   */
  public static int i16le(byte lo, byte hi) {
    return (short) u16le(lo, hi);
  }

  /**
   * Decodes an unsigned 32-bit integer from little-endian byte order.
   * @param b0 the least significant byte
   * @param b1 the second byte
   * @param b2 the third byte
   * @param b3 the most significant byte
   * @return the unsigned 32-bit value as a long
   */
  public static long u32le(byte b0, byte b1, byte b2, byte b3) {
    return ((long)(b0 & 0xFF)) |
         ((long)(b1 & 0xFF) << 8) |
         ((long)(b2 & 0xFF) << 16) |
         ((long)(b3 & 0xFF) << 24);
  }

  /**
   * Converts a byte array into a human-readable hexadecimal string.
   * 
   * @param data the byte array to convert
   * @return the hex string, or an empty string if data is null
   */
  public static String hex(byte[] data) {
    if (data == null) return "";
    StringBuilder sb = new StringBuilder(data.length * 3);
    for (byte b : data) sb.append(String.format("%02X ", b));
    return sb.toString().trim();
  }

    /**
   * Encodes a 32-bit floating-point value into little-endian byte order.
   *
   * The float is converted to its IEEE 754 bit representation and then
   * split into four bytes (least significant byte first).
   * 
   * @param f the float value to encode
   * @return a 4-byte array containing the little-endian representation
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

   //read an unsigned 16-bit little-endian value from two bytes
  public static int u16le(byte lo, byte hi) {
    return (lo & 0xFF) | ((hi & 0xFF) << 8);
  }

  /**
   * Returns the unsigned value of a single byte.
   * 
   * @param b the byte to convert
   * @return the unsigned value as an int(0–255)
   */
  public static int u8(byte b) {
    return b & 0xFF;
  }

  //Sets or clears a single bit in the given bit mask.
  private static int setBit(int mask, int bit, boolean on) {
    return on ? (mask | (1 << bit)) : (mask & ~(1 << bit));
  }

}