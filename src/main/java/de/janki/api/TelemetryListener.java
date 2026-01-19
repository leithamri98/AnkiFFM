package de.janki.api;

//Listener interface for receiving asynchronous telemetry data from Auto

public interface TelemetryListener {
 
  //Speed echo/confirmation from the vehicle (mm/s)
  default void onSpeedUpdate(float speed) {}

  default void onPositionFrame(int msgId, byte[] payload) {
}
  // Called when a new track position was received.
  default void onTrackPosition(TrackPosition pos) {}

  //Raw/unknown message hook (optional, for debugging ).
  default void onRawMessage(int msgId, byte[] payload) {}

  /** Called when a ping response (msgId 0x17) was received from the vehicle. */
  default void onPingResponse() {}

}