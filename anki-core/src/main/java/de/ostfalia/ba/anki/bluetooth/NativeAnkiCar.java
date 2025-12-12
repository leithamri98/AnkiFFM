package de.ostfalia.ba.anki.bluetooth;

import de.ostfalia.ba.anki.api.AnkiCar;
import de.ostfalia.ba.anki.api.AnkiCarId;
import de.ostfalia.ba.anki.api.AnkiException;
import de.ostfalia.ba.anki.ffm.BluezIncNative;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Native Implementierung eines Anki-Autos auf Basis von libanki.so.
 * (über die Foreign Function & Memory API / FFM)
 */

public class NativeAnkiCar extends AnkiCar {

    /** Logger für Debug- und Fehlermeldungen rund um dieses Auto */
    private static final Logger LOG = LoggerFactory.getLogger(NativeAnkiCar.class);

    NativeAnkiCar(AnkiCarId id, String name) {
        super(id, name);
    }

    @Override
    public void setSpeed(int speed, int accel) throws AnkiException {
        try {
            // Aufruf der nativen Funktion aus libanki.so über FFM
            int rc = BluezIncNative.ankiSetSpeed(speed, accel);

            // In der C-API bedeutet rc == 0: OK, rc != 0: Fehler
            if (rc != 0) {
                throw new AnkiException("anki_set_speed(" + speed + "," + accel + ") failed with rc=" + rc);
            }

        } catch (RuntimeException e) {
            throw new AnkiException("Error while calling anki_set_speed", e);
        }
    }

    //Trennt die Verbindung zum aktuellen Fahrzeug
    @Override
    public void disconnect() {
        try {

            // Aufruf des nativen Disconnects (räumt den globalen Kontext in libanki auf)
            BluezIncNative.ankiDisconnect();
            LOG.info("Disconnected Anki car {}", id());

        } catch (RuntimeException e) {

            // Auch hier kapseln wir alle RuntimeExceptions (z.B. aus FFM)
            // in eine AnkiException, damit die Aufrufer eine domänenspezifische Exception
            // erhalten.
            throw new AnkiException("Failed to disconnect car " + id(), e);
            
        } finally {
            
            // Unabhängig davon, ob der native Aufruf erfolgreich war
            setConnected(false);
        }
    }
}