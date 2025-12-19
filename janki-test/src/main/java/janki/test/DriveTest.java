package janki.test;

import janki.api.Auto;
import janki.api.BluetoothNative;

/**
 * test program used to evaluate the API.
 *
 * This class demonstrates how the public API can be used to
 * connect to a vehicle and control its speed.
 */

public final class DriveTest {

  public static void main(String[] args) throws Exception {
    if (args.length != 1) {
      System.out.println("Usage: DriveCli <MAC>");
      return;
    }

    String mac = args[0];

    int speed = 400;
    int accel = 2000;
    long driveMs = 5000;

    System.out.println("Janki Drive CLI");
    System.out.println("Target: " + mac);

    BluetoothNative.init();

    Auto car = new Auto(mac);

    System.out.println("Connecting...");
    car.connect(); // waits until ready

    System.out.println("Enable SDK mode...");
    car.enableSdkMode();
    Thread.sleep(150);

    System.out.println("Drive...");
    car.setSpeed(speed, accel);
    Thread.sleep(driveMs);

    System.out.println("Stop...");
    car.stop(accel);
    Thread.sleep(300);

    System.out.println("Disconnect...");
    car.disconnect();

    System.out.println("Done.");
  }
}