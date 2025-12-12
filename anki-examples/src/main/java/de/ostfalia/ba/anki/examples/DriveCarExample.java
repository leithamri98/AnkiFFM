package de.ostfalia.ba.anki.examples;

import de.ostfalia.ba.anki.api.AnkiAdapter;
import de.ostfalia.ba.anki.api.AnkiCar;
import de.ostfalia.ba.anki.api.AnkiCarId;
import de.ostfalia.ba.anki.api.AnkiCars;
import de.ostfalia.ba.anki.api.AnkiException;
import de.ostfalia.ba.anki.ffm.BluezIncNative;

/**
 * Beispielprogramm zum Steuern eines konkreten Anki-Overdrive-Autos
 * über das Java-API.
 *
 * Ablauf:
 *  1. Adapter (z.B. hci0) öffnen
 *  2. Mit einem Auto (MAC-Adresse) verbinden
 *  3. Geschwindigkeit setzen
 *  4. Native Eventloop (BLE-Events) pumpen
 *  5. Auto stoppen
 *  6. Verbindung und Adapter sauber schließen
 *
 * Die eigentliche BLE-Kommunikation findet vollständig in der nativen
 * Bibliothek (libanki.so / BluezInC) statt. Das Java-Programm ruft
 * ausschließlich die FFM-Wrapper in {@link BluezIncNative} auf.
 */

public class DriveCarExample {

    public static void main(String[] args) {
        //MAC-Adresse:
        String defaultMac = "DD:0D:05:BE:BF:29";  // Erste Auto (Rot/Schwarz)
        // String defaultMac = "C8:84:C9:33:62:0C"; // Zweite Auto (Blau/Schwarz)

        String mac = args.length > 0 ? args[0] : defaultMac;

        final int speed         = 400;   // Zielgeschwindigkeit
        final int accel         = 1000;  // Beschleunigung
        final int beforeMs      = 3000;  // Eventloop vor dem Fahren
        final int driveMs       = 4000;  // Eventloop während der Fahrt
        final int afterMs       = 1000;  // Eventloop nach dem Stop
        final int stopAccel     = 1000;  // Brems-Beschleunigung

        System.out.println("Using MAC address: " + mac);
        System.out.println("Please make sure the Anki car is turned on and in range.");

        try (AnkiAdapter adapter = AnkiCars.defaultAdapter()) {
            System.out.println("Using adapter: " + adapter.name());

            // Java-Repräsentation der MAC-Adresse
            AnkiCarId id = new AnkiCarId(mac);

            System.out.println("Connecting to car " + id + " ...");

            // Verbindung zum Auto aufbauen; wird am Ende des try-Blocks automatisch geschlossen
            try (AnkiCar car = adapter.connect(id)) {
                System.out.println("Connected to car: " + car);
                

                
                // Vor dem ersten setSpeed ein paar Sekunden Events pumpen,
                // damit BLE/SDK-Mode sich komplett einpendeln kann.
                System.out.printf("Pumping events BEFORE driving (%d ms) ...%n", beforeMs);
                int rcBefore = BluezIncNative.ankiPumpEvents(beforeMs);
                System.out.println("ankiPumpEvents(before) returned rc = " + rcBefore);


                // Geschwindigkeit setzen (Fahren)
                System.out.printf("Setting speed to %d (accel=%d) ...%n", speed, accel);
                car.setSpeed(speed, accel);


                // Events pumpen, solange das Auto fahren soll
                System.out.printf("Pumping events WHILE driving (%d ms) ...%n", driveMs);
                int rcDrive = BluezIncNative.ankiPumpEvents(driveMs);
                System.out.println("ankiPumpEvents(drive) returned rc = " + rcDrive);


                // Auto Stoppen
                System.out.printf("Stopping car (accel=%d) ...%n", stopAccel);
                car.setSpeed(0, stopAccel);


                // Noch kurz Events pumpen, damit der Stop-Befehl rausgeht
                System.out.printf("Pumping events AFTER stop (%d ms) ...%n", afterMs);
                int rcAfter = BluezIncNative.ankiPumpEvents(afterMs);
                System.out.println("ankiPumpEvents(after) returned rc = " + rcAfter);

                System.out.println("Done driving, disconnecting ...");
            }

            // Adapter wird automatisch geschlossen
            System.out.println("Adapter closed.");

        } catch (AnkiException e) {
            // Fehlerbehandlung für alle Probleme,
            // die durch das Java-Anki-API ausgelöst werden können.


            // Die Fehlermeldung wird zuerst in einer kurzen Form ausgegeben:
            System.err.println("Anki error: " + e.getMessage());

            // Danach wird der komplette Stacktrace ausgegeben.
            e.printStackTrace();
        }
    }
}