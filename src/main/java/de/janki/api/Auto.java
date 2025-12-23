package de.janki.api;

import de.janki.internal.BincOverdriveFfm;
import de.janki.internal.OverdriveCommands;

/**
 * API for controlling an Anki Overdrive car.
 *
 * This class represents a single vehicle identified by its Bluetooth MAC address.
 */
public final class Auto extends Device {

  // Creates a new car 
  public Auto(String mac) {
    super(mac);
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

    //provides access to telemtry data for this car
    private final ReadAuto reader = new ReadAuto(this);

    //return the telemetry reader associated with this car
    public ReadAuto reader() {
      return reader;
    }
}