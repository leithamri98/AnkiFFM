package de.janki.demo;

import de.janki.api.Auto;
import de.janki.api.BluetoothNative;
import de.janki.api.LightConfig;
import de.janki.api.TelemetryListener;
import de.janki.api.RoadPieceType;
import de.janki.api.TrackPosition;
import de.janki.internal.OverdriveProtocol;

/**
 * test program used to evaluate the API.
 *
 * This class demonstrates how the public API can be used to
 * connect to a vehicle, control its speed and receive data from car (speed,Battery,position...) 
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
    int speed = 500; //mm/s
    int accel = 1000; //mm/s^2

    System.out.println("Target: " + mac);

    //initializes bluetooth-BlueZ infrastructure
    BluetoothNative.init();

    //creates API object representing the car 
    Auto car = new Auto(mac);

    System.out.println("Connecting...");
    //wait until the car is ready and services are resolved than connects
    car.connect(); 

    System.out.println("Enable SDK mode...");
    //is required before sending drive commands
    car.enableSdkMode();
    Thread.sleep(150);

    // configure track material and supercode parsing
    car.setConfigParams(OverdriveProtocol.SUPERCODE_NONE, OverdriveProtocol.TRACK_MATERIAL_PLASTIC);
    Thread.sleep(150);

    System.out.println("Set lights pattern...");
    car.setLightsPattern(new LightConfig[] {
    new LightConfig(LightConfig.CHANNEL_RED,
                    LightConfig.EFFECT_THROB,
                    0, 14, 60),
    new LightConfig(LightConfig.CHANNEL_BLUE,
                    LightConfig.EFFECT_FLASH,
                    0, 14, 30)
    });
    Thread.sleep(300);
    
    System.out.println("Start telemetry...");

    System.out.println("Car Model: " + car.getModel());

    //registers telemetry listener for asynchronous vehicle feedback
    car.reader().onTelemetry(new TelemetryListener() {
    
      //return the applied driving speed
      @Override 
      public void onSpeedUpdate(float s) {
        System.out.println("Speed echo: " + s);
      }

      
      @Override
      public void onTrackPosition(TrackPosition pos) {
      System.out.println(
          "TrackPos: " + pos.pieceType()
              + " roadPieceId=" + pos.roadPieceId()
              + " locationId=" + pos.locationId()
              + " offset=" + pos.offset()
      );

   /**  if (pos.pieceType() == RoadPieceType.START) {
      // beim Start: vorne an (sichtbar)
      car.setSimpleLights(true, false, true, false);
    }
    if (pos.pieceType() == RoadPieceType.FINISH) {
      // beim Finish: alles kurz an
      car.setSimpleLights(true, true, true, true);
    }
*/    }

      @Override
      public void onVehicleDelocalized() {
        System.out.println("WARNING: Vehicle delocalized - lost track position!");
      }

      @Override
      public void onPingResponse() {
        System.out.println("Ping response received (0x17) -> vehicle alive");
      }

      @Override
      public void onBatteryLevel(int raw) {
        System.out.println("Battery level (raw): " + raw);

       // Heuristic: interpret as millivolts (not guaranteed by protocol)
       System.out.printf("Battery (estimated): %.3f V%n", raw / 1000.0);

      }

      @Override
      public void onOffsetUpdate(float offsetMm) {
        System.out.printf("Offset update: %.2f mm%n", offsetMm);
      }

      @Override
      public void onVersion(int version) {
        System.out.println("Vehicle firmware version: " + version  + " (0x" + Integer.toHexString(version).toUpperCase() + ")");
      }

    });

    Thread.sleep(300); // give notifications time to start
    System.out.println("Request battery level...");
    car.requestBatteryLevel();
    Thread.sleep(300);

    System.out.println("Request vehicle version...");
    car.requestVersion();
    Thread.sleep(300);
      
    System.out.println("Calibrate lane offset...");
    car.calibrateLaneOffset();
    Thread.sleep(300);

    System.out.println("Send ping...");
    car.ping();
    Thread.sleep(300);

    System.out.println("-----Drive-----");
    //sends drive command to the car
    car.setSpeed(speed, accel);
    Thread.sleep(800);

    System.out.println("Request Turn Now !...");
    car.turnAroundNow();
    Thread.sleep(5000); 

    System.out.println("Lane change right...");
    car.changeLane(+50.0f);
    Thread.sleep(2000); // wait for lane change + offset update confirmation

    System.out.println("Lane change left...");
    car.changeLane(-20.0f);
    Thread.sleep(2000); // wait for lane change + offset update confirmation

    System.out.println("Lane change right (start)...");
    car.changeLane(+50.0f);

    Thread.sleep(100);

    System.out.println("Cancel lane change NOW...");
    car.cancelLaneChange();

    Thread.sleep(1200);

    System.out.println("Stop...");
    //stops the car by setting speed to zero
    car.stop(accel);
    Thread.sleep(900);

    System.out.println("Disconnect...");
    // send disconnect request to the vehicle before closing BLE connection
    car.sendDisconnect(); 
    Thread.sleep(200); 
    // Close the BLE connection and stop telemetry
    car.disconnect(); 

    System.out.println("-----Done-----");
  }
}