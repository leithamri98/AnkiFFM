package janki.internal;

/**
 * Builds binary command payloads for the Anki Overdrive vehicle.
 * Pure byte-level logic (no FFM / no BluezInC).
 * contains only byte-level message construction logic.
 */
public final class OverdriveCommands {
  private OverdriveCommands() {}

  //Builds the command to enable SDK mode on the vehicle
  //SDK mode is required before sending any control commands 
  //message format: [size=0x03, msg=0x90, 0x01, 0x01] 
  public static byte[] sdkModeEnable() {
    return new byte[] { 0x03, (byte) 0x90, 0x01, 0x01 };
  }

  //builds a speed and acceleration command for the vehicle (mm/s)
  //message format:[size=0x05, msg=0x24, speedLE(2), accelLE(2)]
  public static byte[] setSpeed(int speed, int accel) {
    return new byte[] {
        0x05, 0x24,
        (byte) (speed & 0xFF), (byte) ((speed >>> 8) & 0xFF),
        (byte) (accel & 0xFF), (byte) ((accel >>> 8) & 0xFF)
    };
  }



}