package de.janki.demo;

import de.janki.api.Auto;
import de.janki.api.BluetoothNative;
import de.janki.api.TelemetryListener;
import de.janki.api.TrackPosition;

/**
 * test program used to evaluate the API.
 *
 * This class demonstrates how the public API can be used to
 * connect to a vehicle, control its speed and recieve data from car (speed,Battery,posotion...) 
 */

public final class CarControlTest {

  public static void main(String[] args) throws Exception {
    //Expect exactly one argument: the bluetooth mac-adress of the car
    if (args.length != 1) {
      System.out.println("Usage: DriveCli <MAC>");
      return;
    }

    String mac = args[0];

    //Driving parameters
    int speed = 400; //mm/s
    int accel = 2000; //mm/s^2
    long driveMs = 7000; //drive duration in milliseconds

    System.out.println("Janki Drive CLI");
    System.out.println("Target: " + mac);

    //intiliazes bluetooth-BlueZ infrastructure
    BluetoothNative.init();

    //creates API object representing the car 
    Auto car = new Auto(mac);

    System.out.println("Connecting...");
    //wait until the car is ready and services are resolved than connects
    car.connect(); 

    System.out.println("Model/Name: " + car.getName());

    System.out.println("Enable SDK mode...");
    //is required before sending drive commands
    car.enableSdkMode();
    Thread.sleep(150);

    System.out.println("Start telemetry...");

    System.out.println("Model: " + car.getModel());

    //registers telemetry listener for asynchronous vehicle feedback
    car.reader().onTelemetry(new TelemetryListener() {
    
      //battery level reported by the car (0-100)
    @Override public void onBatteryUpdate(int percent) {
      System.out.println("Battery: " + percent + "%");
    }
    
    //return the applied driving speed
    @Override public void onSpeedUpdate(float speed) {
      System.out.println("Speed echo: " + speed);
    }

  @Override
  public void onTrackPosition(TrackPosition pos) {
    System.out.println("TrackPos: roadPieceId=" + pos.roadPieceId()
        + " locationId=" + pos.locationId()
        + " offset=" + pos.offset());
  }

  });

  Thread.sleep(300); // IMPORTANT: give notifications time to start

System.out.println("Request battery...");
de.janki.internal.BincOverdriveFfm.write(de.janki.internal.OverdriveCommands.batteryLevelRequest());

Thread.sleep(700); // wait for 0x1B to arrive
    
    System.out.println("Drive...");
    //sends drive command to the car
    car.setSpeed(speed, accel);
    Thread.sleep(driveMs);

    System.out.println("Stop...");
    //stops the car by setting speed to zero
    car.stop(accel);
    Thread.sleep(300);

    System.out.println("Disconnect...");
    //disconnects from the car and stop telemtry
    car.disconnect();

    System.out.println("Done.");
  }
}