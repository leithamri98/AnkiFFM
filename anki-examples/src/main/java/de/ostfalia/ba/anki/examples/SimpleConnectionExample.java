package de.ostfalia.ba.anki.examples;

import de.ostfalia.ba.anki.api.AnkiAdapter;
import de.ostfalia.ba.anki.api.AnkiCar;
import de.ostfalia.ba.anki.api.AnkiCarId;
import de.ostfalia.ba.anki.api.AnkiCars;
import de.ostfalia.ba.anki.api.AnkiException;

/**
 * Einfaches Beispiel, das zeigt:
 *
 *  wie man den Standard-Adapter öffnet
 *  wie man sich mit einem bestimmten Anki-Auto verbindet
 *  wie die Verbindung wieder geschlossen wird
 *
 * Dieses Beispiel schickt KEINE Fahrbefehle, sondern demonstriert nur die Verbindung.
 */
public class SimpleConnectionExample {

    public static void main(String[] args) {
        // MAC-Adresse des Autos (z.B. aus ScanCarsExample übernehmen)
        String defaultMac = "DD:0D:05:BE:BF:29";
        String mac = args.length > 0 ? args[0] : defaultMac;

        System.out.println("=== SimpleConnectionExample ===");
        System.out.println("Using MAC address: " + mac);
        System.out.println("Please make sure the Anki car is turned on and in range.");

        // Adapter öffnen (verwaltet die Verbindung zum Bluetooth-Adapter, z.B. hci0)
        try (AnkiAdapter adapter = AnkiCars.defaultAdapter()) {
            System.out.println("Using adapter: " + adapter.name());

            // AnkiCarId kapselt die MAC-Adresse des Fahrzeugs
            AnkiCarId id = new AnkiCarId(mac);

            System.out.println("Connecting to car " + id + " ...");

            // Verbindung zum Auto herstellen.
            // try-with-resources sorgt dafür, dass car.disconnect() aufgerufen wird.
            try (AnkiCar car = adapter.connect(id)) {
                System.out.println("Connected to car: " + car);

                // Hier könnten Fahrbefehle folgen (car.setSpeed(...)),
                // aber in diesem Beispiel machen wir absichtlich nichts weiter.
                System.out.println("Connection successful – no drive commands sent.");
            }

            System.out.println("Car disconnected, adapter will be closed.");
        }
        catch (AnkiException e) {
            // Fachliche Fehler der Anki-API (z.B. Verbindung fehlgeschlagen)
            System.err.println("Anki error in SimpleConnectionExample: " + e.getMessage());
            e.printStackTrace();
        }

        System.out.println("=== SimpleConnectionExample finished ===");
    }
}