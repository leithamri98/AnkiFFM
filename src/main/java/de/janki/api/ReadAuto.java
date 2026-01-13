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

private final Auto auto;

ReadAuto(Auto auto) {
  this.auto = auto;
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

      // Position / localization frames (vehicle -> controller)
if (id == 0x27 || id == 0x29) {
  listener.onPositionFrame(id, p);
}

if (OverdriveCommands.isPositionFrame(id) && p.length >= 8) {
  int roadPieceId = OverdriveCommands.decodeRoadPieceId(p);
  int locationId  = OverdriveCommands.decodeLocationId(p);
  int offset      = OverdriveCommands.decodeOffset(p);

  listener.onTrackPosition(new de.janki.api.TrackPosition(roadPieceId, locationId, offset));
}


      // Battery level response, Paylod[0] contains battery percentage 
if (id == 0x1B && p.length >= 1) {
  int percent = p[0] & 0xFF;
  if (percent <= 100) listener.onBatteryUpdate(percent);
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