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

        // Track position frames (observed ids: 0x27 and 0x29)
        if (id == 0x27 && p.length >= 8) {
          // layout we observed:
          // p[0] = locationId
          // p[1] = roadPieceId
          // p[2..3] = constant(?) (0x10 0xBF)
          // p[4..5] = constant(?) (0x1F 0x49)
          // p[6..7] = offset (u16le)
          int locationId = p[0] & 0xFF;
          int roadPieceId = p[1] & 0xFF;
          int offset = OverdriveCommands.u16le(p[6], p[7]);

          TrackPosition pos = new TrackPosition(roadPieceId, locationId, offset);
          if (pos.isValid()) {
            listener.onTrackPosition(pos);
          }
        }

        // 2) speed echo
        Integer speed = OverdriveCommands.tryDecodeSpeedEcho(id, p);
        if (speed != null) {
          listener.onSpeedUpdate(speed);
          return;
        }

        // 3) track position
        TrackPosition pos = OverdriveCommands.tryDecodeTrackPosition(id, p);
        if (pos != null) {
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