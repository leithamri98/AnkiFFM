package de.ostfalia.ba.anki.api;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import de.ostfalia.ba.anki.bluetooth.NativeAnkiAdapter;

/**
 * Klasse für typische Anki-Operationen.
 * Diese Klasse versteckt die konkrete Implementierung des Adapters
 */
public final class AnkiCars {

    private AnkiCars() {
        // Utility-Klasse
    }

    /**
     * Liefert einen Standardadapter
     *
     * In dieser frühen Phase ist die Methode nur ein Platzhalter.
     */
    public static AnkiAdapter defaultAdapter() {
        // In einfachen Setups verwenden wir standardmäßig "hci0".
        // Später könnte man den Namen konfigurierbar machen.
        return new NativeAnkiAdapter("hci0");
    }

    /**
     * Komfortmethode: scannt mit dem Standardadapter nach Autos.
     *
     * @param timeout Dauer des Scans
     * @return Liste gefundener Autos (evtl. leer)
     */
    public static List<AnkiCar> scan(Duration timeout) {
        // Später:
        // try (var adapter = defaultAdapter()) {
        //     return adapter.scanForCars(timeout);
        // }
        // Aktuell ein sicherer Platzhalter:
        return Collections.emptyList();
    }
}