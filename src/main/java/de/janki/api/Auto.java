package de.janki.api;

import de.janki.internal.OverdriveConnectionFfm;
import de.janki.internal.OverdriveProtocol;

/**
 * API for controlling an Anki Overdrive car.
 * This class represents a single vehicle identified by its Bluetooth MAC address.
 */
public final class Auto extends Device {

  /**
   * Known Anki Overdrive models.
   */
  public enum Model {
    GROUNDSHOCK,
    SKULL,
    UNKNOWN
  }
 
  /**
   * Creates an Anki Overdrive vehicle for the given Mac address.
   * 
   * @param mac the bluetooth MAC address of the vehicle
   */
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

  private Model model = Model.UNKNOWN;

 /**
  * Returns the detected vehicle model.
   *
   * @return the Model of this vehicle
   */
  public Model getModel() {
    return model;
  }

  private final ReadAuto reader = new ReadAuto(this);

  /**
    * Returns the telemetry reader for this vehicle.
    *
    * @return the ReadAuto instance associated with this vehicle
    */
  public ReadAuto reader() { 
    return reader; 
  }

  /** 
   * Enables sdk mode on the car 
   * called before sending drive commands
   */
  public void enableSdkMode() {
    OverdriveConnectionFfm.write(OverdriveProtocol.sdkModeEnable());
  }

  /**
   * Sets the driving speed and acceleration of the vehicle.
   * 
   * @param speedMmPerSec target speed in millimetres per second (mm/s)
   * @param accelMmPerSec2 acceleration in millimetres per second squarded (mm/s²)
   */
  public void setSpeed(int speedMmPerSec, int accelMmPerSec2) {
    OverdriveConnectionFfm.write(OverdriveProtocol.setSpeed(speedMmPerSec, accelMmPerSec2));
  }

  /**
   * Stops the vehicle using the specified deceleration.
   * 
   * @param accelMmPerSec2 deceleration in mm/s² used to bring the vehicle to a stop
   */
  public void stop(int accelMmPerSec2) {
    setSpeed(0, accelMmPerSec2);
  }

  /**
    * Calibrates the lane offset by setting the road center offset to zero.
    *
    * <p>Must be called once after enabling SDK mode and before
    * performing any lane changes.</p>
    */  
   public void calibrateLaneOffset() {
    OverdriveConnectionFfm.write(OverdriveProtocol.setOffsetFromRoadCenter(0.0f));
  }

  /**
   * Initiates a lane change by applying the given offset from the road center.
   * 
   * @param offsetMm lateral offset in millimetres (positive= right, negative= left)
   */
  public void changeLane(float offsetMm) {
    short speed = 200;
    short accel = 1000;
    OverdriveConnectionFfm.write(OverdriveProtocol.changeLane(speed, accel, offsetMm));
  }

  /**
  * Cancels an active lane change maneuver (msgId 0x26).
  * Has effect only if sent while a lane change is still in progress.
  */
  public void cancelLaneChange() {
    OverdriveConnectionFfm.write(OverdriveProtocol.cancelLaneChange());
  }

  /**
   * Sends a ping request to check whether the vehicle is responsive
   */
  public void ping() {
    OverdriveConnectionFfm.write(OverdriveProtocol.pingRequest());
  }

  /**
   * Sets the vehicle lights using the simple SET_LIGHTS command (0x1D).
   *
   * @param headlights true to turn on headlights
   * @param brakelights true to turn on brake lights
   * @param frontlights true to turn on front lights
   * @param engine true to turn on engine/underglow lights
   */
  public void setSimpleLights(boolean headlights, boolean brakelights,
                              boolean frontlights, boolean engine) {
    int mask = OverdriveProtocol.buildSimpleLightMask(headlights, brakelights, frontlights, engine);
    OverdriveConnectionFfm.write(OverdriveProtocol.setLightsMask(mask));
  }

  /** 
   * Requests a 180° U-turn immediately. Vehicle must be moving. 
   */
  public void turnAroundNow() {
    OverdriveConnectionFfm.write(OverdriveProtocol.turn180Immediate());
  }

  /** 
   * Requests a 180° U-turn at the next intersection while driving. 
   */
  public void turnAroundAtNextIntersection() {
    OverdriveConnectionFfm.write(OverdriveProtocol.turn180AtNextIntersection());
  }

  /** 
   * Requests the current battery level from the vehicle. 
   */
  public void requestBatteryLevel() {
    OverdriveConnectionFfm.write(OverdriveProtocol.batteryLevelRequest());
  }

  /** 
   * Requests the vehicle firmware version.
   */
  public void requestVersion() {
    OverdriveConnectionFfm.write(OverdriveProtocol.versionRequest());
  }

  /**
   * Sets vehicle configuration parameters.
   * 
   * @param superCodeParseMask supercode parse mask.
   * @param trackMaterial track surface material.
   */
  public void setConfigParams(int superCodeParseMask, int trackMaterial) {
    OverdriveConnectionFfm.write(
        OverdriveProtocol.setConfigParams(superCodeParseMask, trackMaterial));
  }

  /**
   * Sets a lights pattern on the vehicle using RGB channels with visual effects
   * @param configs
   */
  public void setLightsPattern(LightConfig[] configs) {
    OverdriveConnectionFfm.write(OverdriveProtocol.lightsPattern(configs));
  }

  /**
   * Sends a disconnect request to the vehicle
   */
  public void sendDisconnect() {
    OverdriveConnectionFfm.write(OverdriveProtocol.disconnect());
  }

}