package de.ostfalia.ba.anki.api;

import java.util.Objects;

/**
 * Einfache Wertklasse (Value Object), die die eindeutige Kennung
 * eines Anki-Overdrive-Autos repräsentiert.
 *
 * In unserem Projekt ist diese Kennung die **MAC-Adresse** des Autos.
*/
public final class AnkiCarId {

    // Die vom Nutzer übergebene Auto-ID (MAC-Adresse).
    private final String value;


    // Erzeugt eine neue AnkiCarId
    // Darf nicht NULL sein
    public AnkiCarId(String value) {
        this.value = Objects.requireNonNull(value, "value must not be null");
    }

    public String value() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }


    // zwei IDs mit identischem Inhalt sollen als dasselbe Auto gelten 
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;                                  //gleiche Instanz
        if (!(o instanceof AnkiCarId that)) return false;            // richtiger typ ?
        return value.equals(that.value);                             // vergleich Mac-Strings
    }


    // Berechnet den Hashcode basierend auf dem gespeicherten Wert.
    @Override
    public int hashCode() {
        return value.hashCode();
    }
}
