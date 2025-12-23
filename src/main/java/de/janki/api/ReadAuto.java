package de.janki.api;

import de.janki.internal.BincOverdriveFfm;
import de.janki.internal.OverdriveCommands;


/**
 * Provides read-only access to vehicle telemetry data.
 *
 * This class represents the "read" side of the API and is responsible for
 * receiving asynchronous data from the vehicle, such as speed, battery, position ...
 * and battery state.
 *  
 */
public final class ReadAuto {

  //registered telemetry Listener 
  private TelemetryListener listener;

  //constructor
  ReadAuto(Auto auto) {
  }

 //recieves telemetry data from Vehicle 
public void onTelemetry(TelemetryListener listener) {
  this.listener = listener;
  if (listener == null) return;

  //reset parser before precessing new notifications
  OverdriveCommands.resetParser();

  //Start recieving Read characteristic notifications
  BincOverdriveFfm.startReadNotifications(bytes -> {
    OverdriveCommands.feedNotify(bytes, msg -> {
      int id = msg.msgId();
      byte[] p = msg.payload();

      // 0x36: speed echo from car, payload contains currently speed
      if (id == 0x36 && p.length >= 4) {
        int speedEcho = OverdriveCommands.u16le(p[0], p[1]);
        listener.onSpeedUpdate(speedEcho);
      }

      // Battery level response, Paylod[0] contains battery percentage 
      if (id == 0x1B && p.length >= 1) {
      int percent = p[0] & 0xFF;
      listener.onBatteryUpdate(percent);
      }
    });
  });
  
  //requst battery level once after notifications are active
  BincOverdriveFfm.write(OverdriveCommands.batteryLevelRequest());
}

//stops telemtry reception
public void stop() {
  BincOverdriveFfm.stopReadNotifications();
  this.listener = null;
}

}