package de.janki.api;

import de.janki.internal.BincOverdriveFfm;
import de.janki.internal.OverdriveCommands;

/**
 * Reads telemetry from an Anki Overdrive vehicle via BLE notifications.
 */
public final class ReadAuto {

  //registered telemetry Listener 
  private TelemetryListener listener;

  private final Auto auto;  // optional: default no-op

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

        // Ping response (Vehicle -> Controller)
        if (id == 0x17) {
          listener.onPingResponse();
          return;
        }

        //vehicle version request
        Integer ver = OverdriveCommands.tryDecodeVersion(id, p);
        if (ver != null) {
          listener.onVersion(ver);
          return;
        }

        // Battery level response (Vehicle -> Controller)
        Integer batt = OverdriveCommands.tryDecodeBatteryLevel(id, p);
        if (batt != null) {
          listener.onBatteryLevel(batt);
          return;
        }

        //speed echo
        Integer speed = OverdriveCommands.tryDecodeSpeedEcho(id, p);
        if (speed != null) {
          listener.onSpeedUpdate(speed);
          return;
        }

        //track position
        TrackPosition pos = OverdriveCommands.tryDecodeTrackPosition(id, p);
        if (pos != null && pos.isValid()) {
          listener.onTrackPosition(pos);
          return;
        }

      });
    });
    
    }

  //stops telemtry reception
    public void stop() {
      BincOverdriveFfm.stopReadNotifications();
      this.listener = null;
    }


  }