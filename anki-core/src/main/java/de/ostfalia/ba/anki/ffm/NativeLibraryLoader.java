package de.ostfalia.ba.anki.ffm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hilfsklasse zum Laden der nativen BlueZInC-Bibliothek.
 *
 * Aktuell wird erwartet, dass die Bibliothek als "libBlueZInC.so"
 * im System-Library-Pfad oder in java.library.path liegt.
 *
 * Unter Linux kann das z.B. bedeuten:
 *   - /usr/lib, /usr/local/lib
 *   - oder ein eigener Ordner, der in LD_LIBRARY_PATH eingetragen ist.
 */
public final class NativeLibraryLoader {

    private static final Logger LOG = LoggerFactory.getLogger(NativeLibraryLoader.class);

    /** Basisname der Library, ohne Prefix "lib" und Suffix ".so". */
  private static final String BLUEZ_INC_LIB_NAME = "anki";

    private static volatile boolean loaded = false;

    private NativeLibraryLoader() {
        // Utility-Klasse
    }

    /**
     * Lädt die BlueZInC-Bibliothek genau einmal in den aktuellen Prozess.
     *
     * @return der verwendete Library-Name (z.B. "BlueZInC")
     * @throws UnsatisfiedLinkError wenn die Bibliothek nicht gefunden werden kann
     */
    public static String loadBluezInc() {
        if (loaded) {
            return BLUEZ_INC_LIB_NAME;
        }

        synchronized (NativeLibraryLoader.class) {
            if (loaded) {
                return BLUEZ_INC_LIB_NAME;
            }

            try {
                // Erwartet "libBlueZInC.so" im Library-Pfad
                System.loadLibrary(BLUEZ_INC_LIB_NAME);
                LOG.info("Successfully loaded native library '{}'", BLUEZ_INC_LIB_NAME);
                loaded = true;
                return BLUEZ_INC_LIB_NAME;
            } catch (UnsatisfiedLinkError e) {
                LOG.error(
                        """
                        Could not load native library '{}'.
                        Make sure libBlueZInC.so is installed on your system and reachable via:
                          - java.library.path   or
                          - the system's default library search path (e.g. LD_LIBRARY_PATH on Linux).
                        """,
                        BLUEZ_INC_LIB_NAME,
                        e
                );
                throw e;
            }
        }
    }
}