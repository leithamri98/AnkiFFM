package de.janki.api;

import de.janki.internal.OverdriveConnectionFfm;
import de.janki.internal.OverdriveProtocol;

/**
 * Reads telemetry from an Anki Overdrive vehicle via BLE notifications.
 */
public final class ReadAuto {

  /** registered telemetry Listener. */ 
  private TelemetryListener listener;

  /** The vehicle this reader is associated with. */
  private final Auto auto;

  /**
   * Creates a telemetry reader for the given vehicle.
   *
   * @param auto the Auto instance this reader belongs to
   */
  ReadAuto(Auto auto) {
    this.auto = auto;
  }

  /**
   * Registers a TelemetryListener and starts receiving 
   * BLE notification frames from the vehicle
   * 
   * @param listener the telemetry listener to register
   */
  // Receives telemetry data from Vehicle 
  public void onTelemetry(TelemetryListener listener) {
    this.listener = listener;
    if (listener == null) return;

    // Reset parser before processing new notifications
    OverdriveProtocol.resetParser();

    //Start receiving Read characteristic notifications
    OverdriveConnectionFfm.startReadNotifications(bytes -> {
      OverdriveProtocol.feedNotify(bytes, msg -> {
        int id = msg.msgId();
        byte[] p = msg.payload();

        // Ping response (Vehicle -> Controller)
        if (id == 0x17) {
          listener.onPingResponse();
          return;
        }

        // Vehicle version request
        Integer ver = OverdriveProtocol.tryDecodeVersion(id, p);
        if (ver != null) {
          listener.onVersion(ver);
          return;
        }

        // Battery level response (Vehicle -> Controller)
        Integer batt = OverdriveProtocol.tryDecodeBatteryLevel(id, p);
        if (batt != null) {
          listener.onBatteryLevel(batt);
          return;
        }

        // Speed echo
        Integer speed = OverdriveProtocol.tryDecodeSpeedEcho(id, p);
        if (speed != null) {
          listener.onSpeedUpdate(speed);
          return;
        }

        // Track position
        TrackPosition pos = OverdriveProtocol.tryDecodeTrackPosition(id, p);
        if (pos != null && pos.isValid()) {
          listener.onTrackPosition(pos);
          return;
        }

        //Vehicle delocalized
        if (OverdriveProtocol.isVehicleDelocalized(id)) {
          listener.onVehicleDelocalized();
          return;
        }

        // Offset from road center update
        Float offset = OverdriveProtocol.tryDecodeOffsetUpdate(id, p);
        if (offset != null) {
          listener.onOffsetUpdate(offset);
          return;
        }

      });
    });
    }

    /** 
     * Stops telemetry reception and unregsters the current listener. 
     */
    public void stop() {
      OverdriveConnectionFfm.stopReadNotifications();
      this.listener = null;
    }


  }