package de.ostfalia.ba.anki.examples;

import de.ostfalia.ba.anki.api.AnkiAdapter;
import de.ostfalia.ba.anki.api.AnkiCar;
import de.ostfalia.ba.anki.api.AnkiCarId;
import de.ostfalia.ba.anki.api.AnkiCars;
import de.ostfalia.ba.anki.api.AnkiException;

/**
 * Beispiel für eine einfache Geschwindigkeitsrampe:
 *
 *  Mit einem Anki-Auto verbinden
 *  In mehreren Schritten beschleunigen
 *  Eine kurze Zeit mit Maximalgeschwindigkeit fahren
 *  In mehreren Schritten abbremsen
 *
 * Alle Fahrbefehle werden über das Java-API (AnkiCar.setSpeed) gesendet.
 */
public class SpeedRampExample {

    public static void main(String[] args) throws InterruptedException {
        // MAC-Adresse des Autos (z.B. von ScanCarsExample übernehmen)
        String defaultMac = "DD:0D:05:BE:BF:29";
        String mac = args.length > 0 ? args[0] : defaultMac;

        // Fahr-Parameter
        int accel          = 1000;  // konstanter Beschleunigungswert
        int[] upSpeeds     = {200, 400, 600, 800}; // Aufwärtsrampe
        int[] downSpeeds   = {600, 400, 200, 0};   // Abwärtsrampe
        int stepDelayMs    = 1000;  // Pause zwischen den Rampen-Schritten
        int cruiseTimeMs   = 3000;  // Zeit bei Maximalgeschwindigkeit (800)

        System.out.println("=== SpeedRampExample ===");
        System.out.println("Using MAC address: " + mac);
        System.out.println("Please make sure the Anki car is on the track and in range.");

        try (AnkiAdapter adapter = AnkiCars.defaultAdapter()) {
            System.out.println("Using adapter: " + adapter.name());

            AnkiCarId id = new AnkiCarId(mac);
            System.out.println("Connecting to car " + id + " ...");

            try (AnkiCar car = adapter.connect(id)) {
                System.out.println("Connected to car: " + car);

                // Aufwärtsrampe: langsam schneller werden 
                System.out.println("Accelerating in steps ...");
                for (int speed : upSpeeds) {
                    System.out.printf("  -> setSpeed(%d, accel=%d)%n", speed, accel);
                    car.setSpeed(speed, accel);
                    Thread.sleep(stepDelayMs);
                }

                // kurze Phase mit Maximalgeschwindigkeit
                System.out.printf("Cruising at %d for %d ms ...%n", upSpeeds[upSpeeds.length - 1], cruiseTimeMs);
                Thread.sleep(cruiseTimeMs);

                // Abwärtsrampe: langsam langsamer werden bis 0 
                System.out.println("Decelerating in steps ...");
                for (int speed : downSpeeds) {
                    System.out.printf("  -> setSpeed(%d, accel=%d)%n", speed, accel);
                    car.setSpeed(speed, accel);
                    Thread.sleep(stepDelayMs);
                }

                System.out.println("Ramp finished, car should be stopped.");
            }

            System.out.println("Car disconnected, adapter will be closed.");
        }
        catch (AnkiException e) {
            System.err.println("Anki error in SpeedRampExample: " + e.getMessage());
            e.printStackTrace();
        }

        System.out.println("=== SpeedRampExample finished ===");
    }
}