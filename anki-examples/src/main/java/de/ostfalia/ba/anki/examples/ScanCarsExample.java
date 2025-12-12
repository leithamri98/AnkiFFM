package de.ostfalia.ba.anki.examples;

import de.ostfalia.ba.anki.api.AnkiAdapter;
import de.ostfalia.ba.anki.api.AnkiCar;
import de.ostfalia.ba.anki.api.AnkiCars;

import java.time.Duration;
import java.util.List;

/**
 * Einfaches Beispielprogramm, das das Java-API verwendet,
 * um nach Anki-Autos zu scannen.
 *
 * Aktuell ist die Scan-Implementierung noch ein Stub und liefert
 * immer eine leere Liste zurück.
 */
public class ScanCarsExample {

    public static void main(String[] args) {
        try (AnkiAdapter adapter = AnkiCars.defaultAdapter()) {
            System.out.println("Using adapter: " + adapter.name());
            System.out.println("Scanning for Anki cars (stub implementation) ...");

            List<AnkiCar> cars = adapter.scanForCars(Duration.ofSeconds(5));

            if (cars.isEmpty()) {
                System.out.println("No Anki cars found (or scan not implemented yet).");
            } else {
                System.out.println("Found " + cars.size() + " Anki car(s):");
                for (AnkiCar car : cars) {
                    System.out.printf("- %s (id=%s)%n", car.name(), car.id());
                }
            }
        }
    }
}
