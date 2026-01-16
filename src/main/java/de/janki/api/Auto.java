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
    short speed = 400;
    short accel = 2000;
    BincOverdriveFfm.write(OverdriveCommands.changeLane(speed, accel, offsetMm));
  }

}