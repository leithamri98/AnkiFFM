package de.ostfalia.ba.anki.api;

/**
 * Laufzeitfehler, die beim Zugriff auf Anki-Overdrive-Funktionalität auftreten.
 *
 * Diese Exception kapselt sowohl interne Fehler in der FFM-Schicht als auch
 * Fehler aus der nativen Bibliothek.
 */

public class AnkiException extends RuntimeException {

    public AnkiException(String message) {
        super(message);
    }

    public AnkiException(String message, Throwable cause) {
        super(message, cause);
    }

    public AnkiException(Throwable cause) {
        super(cause);
    }
}