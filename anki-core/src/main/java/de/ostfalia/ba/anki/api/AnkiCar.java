package de.ostfalia.ba.anki.api;

import java.util.Objects;

/**
 * Repräsentiert ein einzelnes Anki-Overdrive-Auto.
 *
 * Diese Klasse ist Teil des öffentlichen API und kapselt die Details
 * der Bluetooth-/FFM-Implementierung.
 */
public class AnkiCar implements AutoCloseable {

    private final AnkiCarId id;
    private final String name;

    private volatile boolean connected;

    /**
     * Einfache Konstruktorvariante, um das Beispiel HelloAnki lauffähig zu halten.
     * In der eigentlichen Anwendung sollte eher der Konstruktor mit AnkiCarId
     * verwendet werden.
     */
    public AnkiCar(String id) {
        this(new AnkiCarId(id), id);
    }

    public AnkiCar(AnkiCarId id, String name) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.name = Objects.requireNonNullElse(name, id.value());
    }

    public AnkiCarId id() {
        return id;
    }

    public AnkiCarId getId() {
    return id;
}

    public String name() {
        return name;
    }

    
    // return true, wenn nach außen eine aktive Verbindung zum Auto besteht.
     
    public boolean isConnected() {
        return connected;
    }

    /**
    * Nur für Implementierungen des API gedacht, um den Verbindungsstatus zu setzen.
    */
    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    /**
     * Setzt die Geschwindigkeit des Autos.
     *
     * @param speed   Geschwindigkeit, z.B. in mm/s
     * @param accel   Beschleunigung, z.B. in mm/s^2
     * @throws AnkiException wenn der Befehl nicht gesendet werden kann
     */
    public void setSpeed(int speed, int accel) throws AnkiException {
        throw new UnsupportedOperationException("setSpeed(...) not implemented yet");
    }

    /**
     * Ändert die Spur relativ zur aktuellen Position.
     *
     * @param laneOffset Anzahl der Spuren (+1 = eine nach rechts, -1 = eine nach links)
     * @throws AnkiException bei Fehlern im Kommunikationskanal
     */
    public void changeLane(int laneOffset) throws AnkiException {
        throw new UnsupportedOperationException("changeLane(...) not implemented yet");
    }

    // Stoppt das Auto
    public void stop() throws AnkiException {
        setSpeed(0, 0);
    }

    // Trennt Verbindung zum Auto
    public void disconnect() {
        // Später: echten Disconnect über native Schicht ausführen
        this.connected = false;
    }

    
    @Override
    public void close() {
        disconnect();
    }

    @Override
    public String toString() {
        return "AnkiCar{" +
               "id=" + id +
               ", name='" + name + '\'' +
               ", connected=" + connected +
               '}';
    }
}