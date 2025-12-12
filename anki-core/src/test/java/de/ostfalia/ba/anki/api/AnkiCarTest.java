package de.ostfalia.ba.anki.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnkiCarTest {

    @Test
    void idIsStoredCorrectly() {
        AnkiCar car = new AnkiCar(new AnkiCarId("Test123"), "DemoCar");

        // Variante 1: direkt auf den String-Wert prüfen
        assertEquals("Test123", car.id().value());

        // Optional: zusätzlich prüfen, dass der Name gesetzt wurde
        assertEquals("DemoCar", car.name());
    }
}