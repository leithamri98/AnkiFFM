package de.ostfalia.ba.anki.api;

import java.time.Duration;
import java.util.List;

/**
 * Repräsentiert einen Bluetooth-Adapter (z.B. hci0) und bietet Methoden,
 * um nach Anki-Autos zu scannen und Verbindungen aufzubauen.
 */
public interface AnkiAdapter extends AutoCloseable {

    //return Name des Adapters (z.B. "hci0").
    String name();

    /**
     * Scannt nach Anki-Autos in Reichweite.
     *
     * @param timeout Dauer des Scans
     * @return Liste gefundener Autos (evtl. leer, nie {@code null})
     * @throws AnkiException bei Fehlern im Bluetooth-Stack oder der nativen Bibliothek
     */
    List<AnkiCar> scanForCars(Duration timeout) throws AnkiException;

    /**
     * Verbindet sich mit einem Auto anhand seiner ID.
     *
     * @param id Identifikation (typischerweise MAC-Adresse)
     * @return Ein verbundenes {@link AnkiCar}-Objekt
     * @throws AnkiException wenn Verbindung nicht möglich ist
     */
    AnkiCar connect(AnkiCarId id) throws AnkiException;

    
    // Freigeben von Ressourcen des Adapters.
    @Override
    void close();
}