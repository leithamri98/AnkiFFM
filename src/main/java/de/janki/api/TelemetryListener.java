package de.janki.api;

//Listener interface for receiving asynchronous telemetry data from Auto

public interface TelemetryListener {

  default void onBatteryUpdate(int percent) {}
  default void onSpeedUpdate(float speed) {}
  default void onPositionUpdate(float x, float y, float angle) {}
  default void onPositionFrame(int msgId, byte[] payload) {
  // optional: default no-op
}
  /** Called when a new track position was received. */
  default void onTrackPosition(TrackPosition pos) {}

}