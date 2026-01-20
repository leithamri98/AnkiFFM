package de.janki.api;

import de.janki.internal.BincOverdriveFfm;
import de.janki.internal.OverdriveCommands;

/**
 * API for controlling an Anki Overdrive car.
 * This class represents a single vehicle identified by its Bluetooth MAC address.
 */
public final class Auto extends Device {

  public Auto(String mac) {
    super(mac);

    if ("DD:0D:05:BE:BF:29".equalsIgnoreCase(mac)) {
      this.model = Model.SKULL;         
    } else if ("C8:84:C9:33:62:0C".equalsIgnoreCase(mac)) {
      this.model = Model.GROUNDSHOCK;   
    } else {
      this.model = Model.UNKNOWN;
    }
  }

  public enum Model {
  GROUNDSHOCK,
  SKULL,
  UNKNOWN
}

  private Model model = Model.UNKNOWN;

  public Model getModel() {
    return model;
  }

  //enables sdk mode on the car 
  //called before sending drive commands
  public void enableSdkMode() {
    BincOverdriveFfm.write(OverdriveCommands.sdkModeEnable());
  }

  //sets  the driving speed and acceleration of the car (in millimeteres per second mm/s)
  public void setSpeed(int speedMmPerSec, int accelMmPerSec2) {
    BincOverdriveFfm.write(OverdriveCommands.setSpeed(speedMmPerSec, accelMmPerSec2));
  }

  //stops the car 
  public void stop(int accelMmPerSec2) {
    setSpeed(0, accelMmPerSec2);
  }


  private final ReadAuto reader = new ReadAuto(this);
    public ReadAuto reader() { 
      return reader; 
    }

  // Call once after SDK mode, before first lane change
  public void calibrateLaneOffset() {
    BincOverdriveFfm.write(OverdriveCommands.setOffsetFromRoadCenter(0.0f));
  }

  // Lane change: offset in mm (e.g. +50 = right, -50 = left)
  public void changeLane(float offsetMm) {
    short speed = 200;
    short accel = 1000;
    BincOverdriveFfm.write(OverdriveCommands.changeLane(speed, accel, offsetMm));
  }

  /**
 * Cancels an active lane change maneuver (msgId 0x26).
 * Has effect only if sent while a lane change is still in progress.
 */
  public void cancelLaneChange() {
    BincOverdriveFfm.write(OverdriveCommands.cancelLaneChange());
  }

  //Sends a ping request to check whether the vehicle is responsive
  public void ping() {
    BincOverdriveFfm.write(OverdriveCommands.pingRequest());
  }

/**
 * Sets the vehicle lights using the simple SET_LIGHTS command (0x1D).
 *
 * This method controls the on/off state of the predefined light groups
 * (headlights, brake lights, front lights, engine/underglow lights)
 * by constructing and sending a light_mask as defined in protocol.h.
 */
  public void setSimpleLights(boolean headlights, boolean brakelights,
                              boolean frontlights, boolean engine) {
    int mask = OverdriveCommands.buildSimpleLightMask(headlights, brakelights, frontlights, engine);
    BincOverdriveFfm.write(OverdriveCommands.setLightsMask(mask));
  }

    /** Requests a 180° U-turn immediately. Vehicle must be moving. */
  public void turnAroundNow() {
    BincOverdriveFfm.write(OverdriveCommands.turn180Immediate());
  }

  /** Requests a 180° U-turn at the next intersection while driving. */
  public void turnAroundAtNextIntersection() {
    BincOverdriveFfm.write(OverdriveCommands.turn180AtNextIntersection());
  }

  /** Requests the current battery level from the vehicle (0x1A). */
  public void requestBatteryLevel() {
    BincOverdriveFfm.write(OverdriveCommands.batteryLevelRequest());
  }

  /** Requests the vehicle firmware version (0x18). */
  public void requestVersion() {
    BincOverdriveFfm.write(OverdriveCommands.versionRequest());
  }

}