package de.ostfalia.ba.anki.bluetooth;

import de.ostfalia.ba.anki.api.AnkiAdapter;
import de.ostfalia.ba.anki.api.AnkiCar;
import de.ostfalia.ba.anki.api.AnkiCarId;
import de.ostfalia.ba.anki.api.AnkiException;
import de.ostfalia.ba.anki.ffm.BluezIncNative;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Native Implementierung von {@link AnkiAdapter} auf Basis von libanki.so und FFM.
 * Aufgaben dieses Adapters:
 * Initialisierung der nativen Bibliothek 
 * Scannen nach Anki-Overdrive-Autos 
 * Aufbau einer Verbindung zu einem Auto
 * rzeugen eines konkretenObjekts für das aktuell verbundene Fahrzeug.
 */

public class NativeAnkiAdapter implements AnkiAdapter {

    private static final Logger LOG = LoggerFactory.getLogger(NativeAnkiAdapter.class);

    // Anzeigename des verwendeten Bluetooth-Adapters 
    private final String name;

    // Fragt ob dieser Adapter bereits geschlossen wurde.
    private volatile boolean closed = false;


     /** Erzeugt einen neuen NativeAnkiAdapter mit dem gegebenen Namen
     *   und initialisiert dabei die native Bibliothek. */ 
    public NativeAnkiAdapter(String name) {
        this.name = Objects.requireNonNull(name, "name must not be null");

        try {

            // Initialisiert die native C-Bibliothek (libanki.so) über FFM.
            // Intern wird u.a. anki_init() aufgerufen.
            BluezIncNative.initLibrary();
            LOG.info("NativeAnkiAdapter '{}' initialized (anki_init OK).", name);

        } catch (RuntimeException e) {

            // Alle RuntimeExceptions aus der FFM-Schicht werden hier in eine
            // domänenspezifische AnkiException verpackt.
            throw new AnkiException("Failed to initialize native Anki library for adapter '" + name + "'", e);
        }
    }

    //Name des Adapters
    @Override
    public String name() {
        return name;
    }


    //Führt einen Scan nach vorhandenen Anki-Overdrive-Autos durch.
    @Override
    public List<AnkiCar> scanForCars(Duration timeout) throws AnkiException {
        if (closed) {
            throw new AnkiException("Adapter '" + name + "' is already closed");
        }
        Objects.requireNonNull(timeout, "timeout must not be null");

        LOG.info("Scanning for Anki cars on adapter '{}' for {} ms (native scan_and_print).",
                 name, timeout.toMillis());

        try {

            // Aufruf der nativen Scan-Funktion. Diese schreibt die gefundenen
            // Geräte aktuell nur in die Konsole
            int rc = BluezIncNative.ankiScanAndPrint();
            if (rc != 0) {
                LOG.warn("anki_scan_and_print() returned rc={}", rc);
            }
            
            // strukturiert nach Java zurückzugeben (z.B. als Liste von
            // MAC-Adressen), statt nur in die Konsole zu drucken.
            return Collections.emptyList();

        } catch (RuntimeException e) {
            throw new AnkiException("Failed to scan for Anki cars on adapter '" + name + "'", e);
        }
    }

    //Baut eine Verbindung zu einem Anki-Overdrive-Auto mit der gegebenen AnkiCarId auf .
   @Override
public AnkiCar connect(AnkiCarId id) throws AnkiException {

    if (closed) {
        throw new AnkiException("Adapter '" + name + "' is already closed");
    }
    Objects.requireNonNull(id, "id must not be null");


    //Dient vor allem zu Debug-/Diagnosezwecken und hat keine direkte Auswirkung auf den folgenden Verbindungsaufbau.
    LOG.info("Scanning before connect (like C main) ...");
    int scanRc = BluezIncNative.ankiScanAndPrint();
    LOG.info("anki_scan_and_print() before connect returned {}", scanRc);

    LOG.info("Connecting to Anki car {} on adapter '{}'", id, name);

    try {
         // Verbindungsaufbau zum angegebenen Fahrzeug über die MAC-Adresse.
        int rcConnect = BluezIncNative.ankiConnect(id.value());
        if (rcConnect != 0) {
            throw new AnkiException("anki_connect(" + id.value() + ") failed with rc=" + rcConnect);
        }

         // Verbindungsaufbau zum angegebenen Fahrzeug über die MAC-Adresse.
        int timeoutMs = 10_000;
        int rcWait = BluezIncNative.ankiWaitForConnection(timeoutMs);

        if (rcWait != 0) {
            throw new AnkiException("anki_wait_for_connection(" + timeoutMs + " ms) failed with rc=" + rcWait);
        }

        // Java-Repräsentation des aktuell verbundenen Fahrzeugs erzeugen.
        // Als Name verwenden wir hier (einfach) ebenfalls die MAC-Adresse.
        NativeAnkiCar car = new NativeAnkiCar(id, id.value());
        car.setConnected(true);

        LOG.info("Successfully connected to Anki car {} on adapter '{}'", id, name);
        return car;

    } catch (RuntimeException e) {
        throw new AnkiException("Error while connecting to car " + id, e);
    }
}

    
    // Adapter schliessen 
    @Override
    public void close() {
        if (!closed) {
            LOG.info("Closing Anki adapter '{}'", name);
            closed = true;
            // eine globale anki_disconnect() rufst du eher im Car.disconnect(),
            // weil die Verbindung zum Auto gehört, nicht zum Adapter.
        }
    }
}