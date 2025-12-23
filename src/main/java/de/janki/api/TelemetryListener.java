package de.janki.api;

//Listener interface for receiving asynchronous telemetry data from Auto

public interface TelemetryListener {

  default void onBatteryUpdate(int percent) {}
  default void onSpeedUpdate(float speed) {}
  default void onPositionUpdate(float x, float y, float angle) {}

}