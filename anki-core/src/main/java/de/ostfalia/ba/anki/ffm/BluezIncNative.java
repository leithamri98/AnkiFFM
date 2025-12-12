package de.ostfalia.ba.anki.ffm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Objects;
import java.util.Stack;

import static java.lang.foreign.ValueLayout.*;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * FFM-Bindings für die Anki-C-API in libanki.so.
 *
 * Gemappte Funktionen (laut anki.h):
 *  - int anki_init(void);
 *  - int anki_connect(const char *address);
 *  - void anki_disconnect(void);
 *  - int anki_set_speed(int speed, int accel);
 *  - int anki_set_sdk_mode(void);
 *  - int anki_is_anki_car_name(const char *name);
 *  - int anki_scan_and_print(void);
 *  - int anki_wait_for_connection(int timeout_ms);
 */
public final class BluezIncNative {

    private static final Logger LOG = LoggerFactory.getLogger(BluezIncNative.class);

    private static final Arena ARENA;
    private static final Linker LINKER;
    private static final SymbolLookup SYMBOL_LOOKUP;

    private static final MethodHandle MH_ANKI_INIT;
    private static final MethodHandle MH_ANKI_CONNECT;
    private static final MethodHandle MH_ANKI_DISCONNECT;
    private static final MethodHandle MH_ANKI_SET_SPEED;
    private static final MethodHandle MH_ANKI_SET_SDK_MODE;
    private static final MethodHandle MH_ANKI_IS_ANKI_CAR_NAME;
    private static final MethodHandle MH_ANKI_SCAN_AND_PRINT;
    private static final MethodHandle MH_ANKI_WAIT_FOR_CONNECTION;
    private static final MethodHandle MH_ANKI_PUMP_EVENTS;


    static {
        try {
            //Native Library EINMAL laden (libanki.so)
            NativeLibraryLoader.loadBluezInc();

            //FFM-Basis
            ARENA = Arena.ofShared();
            LINKER = Linker.nativeLinker();

            //Library-Dateiname (z.B. libanki.so) bestimmen
            String libFileName = System.mapLibraryName("anki");
            LOG.info("Using library file name '{}' for FFM lookup.", libFileName);

            //SymbolLookup für libanki.so
            SYMBOL_LOOKUP = SymbolLookup.libraryLookup(libFileName, ARENA);

            //MethodHandles für alle Anki-Funktionen aufbauen

            // int anki_init(void);
            MH_ANKI_INIT = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_init").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_init' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT)
            );


            // int anki_connect(const char *address);
            MH_ANKI_CONNECT = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_connect").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_connect' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS)
            );

            // void anki_disconnect(void);
            MH_ANKI_DISCONNECT = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_disconnect").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_disconnect' not found in " + libFileName)),
                    FunctionDescriptor.ofVoid()
            );

            // int anki_set_speed(int speed, int accel);
            MH_ANKI_SET_SPEED = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_set_speed").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_set_speed' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT)
            );

            // int anki_set_sdk_mode(void);
            MH_ANKI_SET_SDK_MODE = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_set_sdk_mode").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_set_sdk_mode' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT)
            );

            // int anki_is_anki_car_name(const char *name);
            MH_ANKI_IS_ANKI_CAR_NAME = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_is_anki_car_name").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_is_anki_car_name' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS)
            );

            // int anki_scan_and_print(void);
            MH_ANKI_SCAN_AND_PRINT = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_scan_and_print").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_scan_and_print' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT)
            );

            // int anki_wait_for_connection(int timeout_ms);
            MH_ANKI_WAIT_FOR_CONNECTION = LINKER.downcallHandle(
                    SYMBOL_LOOKUP.find("anki_wait_for_connection").orElseThrow(
                            () -> new UnsatisfiedLinkError("Symbol 'anki_wait_for_connection' not found in " + libFileName)),
                    FunctionDescriptor.of(JAVA_INT, JAVA_INT)
            );

        
            MH_ANKI_PUMP_EVENTS = LINKER.downcallHandle(
                SYMBOL_LOOKUP.find("anki_pump_events").orElseThrow(),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT) // (int) -> int
            );


            LOG.info("BluezIncNative initialized successfully (Anki API mapped in {}).", libFileName);

     

        } catch (Throwable t) {
            LOG.error("Failed to initialize BluezIncNative.", t);
            throw new ExceptionInInitializerError(t);
        }


        
    
    }

    private BluezIncNative() {
        // Utility
    }

    
    // ---------- Low-Level Wrapper ----------

    /** 
     * Diese Funktion initialisiert:
     * BlueZ Adapter (hci0)
     * internen Zustand der nativen Anki-Bibliothek
     * return 0 -> erfolgreich ; !=0 -> Fehlercode aus C
    */
    public static int ankiInit() {
        try {
            int rc = (int) MH_ANKI_INIT.invokeExact();
            LOG.info("anki_init() returned {}", rc);
            return rc;
        } catch (Throwable t) {
            // RuntimeException, weil Fehler in nativen Aufrufen immer fatal sind
            throw new RuntimeException("Calling anki_init() failed", t);
        }
    }

    /**
     * Ruft `int anki_connect(const char *address)` auf.
     * return 0  → Connect gestartet  ; !=0 → Fehler
    */
    public static int ankiConnect(String address) {
        try {
            MemorySegment cAddress = ARENA.allocateFrom(address);
            int rc = (int) MH_ANKI_CONNECT.invokeExact(cAddress);
            LOG.info("anki_connect({}) returned {}", address, rc);
            return rc;
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_connect(...) failed", t);
        }
    }


    /**
     * Ruft `int anki_disconnect(void)` auf.
     * Trennt die BLE-Verbindung zum Auto und gibt native Ressourcen frei.
    */
    public static void ankiDisconnect() {
        try {
            MH_ANKI_DISCONNECT.invokeExact();
            LOG.info("anki_disconnect() called");
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_disconnect() failed", t);
        }
    }

    /**
        * Ruft `int anki_set_speed(int speed, int accel)` auf.
        *
        * Die Bibliothek übersetzt diese Werte in das BLE-Protokoll
        * für das Overdrive-Auto und sendet sie an die Command-Characteristic.
        *
        * Rückgabewert: 0  → OK
        */
    public static int ankiSetSpeed(int speed, int accel) {
        try {
            int rc = (int) MH_ANKI_SET_SPEED.invokeExact(speed, accel);
            LOG.debug("anki_set_speed({}, {}) returned {}", speed, accel, rc);
            return rc;
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_set_speed(...) failed", t);
        }
    }

    /**
        * Aktiviert den offiziellen "SDK Mode" des Autos.
        * 
        * Ohne SDK Mode ignoriert das Auto Geschwindigkeitsbefehle.
        * Diese Funktion wird automatisch beim Verbindungsaufbau aufgerufen.
        *
        * Rückgabewert: 0  → OK
    */
    public static int ankiSetSdkMode() {
        try {
            int rc = (int) MH_ANKI_SET_SDK_MODE.invokeExact();
            LOG.info("anki_set_sdk_mode() returned {}", rc);
            return rc;
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_set_sdk_mode() failed", t);
        }
    }

    // Ruft `int anki_is_anki_car_name(const char *name)` auf.
    //  Prüft, ob ein BLE-Gerätename wahrscheinlich ein Overdrive-Auto ist.
    public static int ankiIsAnkiCarName(String name) {
        try {
            MemorySegment cName = ARENA.allocateFrom(name);
            int rc = (int) MH_ANKI_IS_ANKI_CAR_NAME.invokeExact(cName);
            LOG.debug("anki_is_anki_car_name({}) returned {}", name, rc);
            return rc;
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_is_anki_car_name(...) failed", t);
        }
    }


    // Ruft `int anki_scan_and_print(void)` auf.
    // Die C-Bibliothek druckt gefundene BLE-Geräte direkt auf stdout.
    // Rückgabewert: Anzahl gefundener Anki-Autos oder 0
    public static int ankiScanAndPrint() {
        try {
            int rc = (int) MH_ANKI_SCAN_AND_PRINT.invokeExact();
            LOG.info("anki_scan_and_print() returned {}", rc);
            return rc;
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_scan_and_print() failed", t);
        }
    }

    // Ruft `int anki_wait_for_connection(int timeout_ms)` auf.
    // Wartet darauf, dass: BLE-Verbindung hergestellt wird und cmd-characteristic gefunden wurde .
    //Rückgabewert: 02 -> Verbindung bereit
    public static int ankiWaitForConnection(int timeoutMs) {
        try {
            int rc = (int) MH_ANKI_WAIT_FOR_CONNECTION.invokeExact(timeoutMs);
            LOG.info("anki_wait_for_connection({} ms) returned {}", timeoutMs, rc);
            return rc;
        } catch (Throwable t) {
            throw new RuntimeException("Calling anki_wait_for_connection(...) failed", t);
        }
    }


    // Ruft `int anki_pump_events(int duration_ms)` auf.
    // verarbeitet BLE-Events in einer Schleife, damit : WriteValues übertragen werden - Notifications empfangen werden - der Bluetooth-Stack reagiert
    // Wenn diese Funktion *nicht regelmäßig aufgerufen wird, kann das Auto NICHT fahren → Commands bleiben "pending".
    public static int ankiPumpEvents(int durationMs) {
        try {
            return (int) MH_ANKI_PUMP_EVENTS.invokeExact(durationMs);
        } catch (Throwable t) {
            throw new RuntimeException("Error while calling anki_pump_events(" + durationMs + ")", t);
        }
    }

 

    // ---------- Convenience ----------

    /**
     * Initialisiert die Anki-Bibliothek und wirft bei Fehlern eine RuntimeException.
     */
    public static void initLibrary() {
        int rc = ankiInit();
        if (rc != 0) {
            throw new RuntimeException("anki_init() failed with error code " + rc);
        }
    }

    public static Arena arena() {
        return ARENA;
    }

    public static Linker linker() {
        return LINKER;
    }

    public static SymbolLookup symbolLookup() {
        return SYMBOL_LOOKUP;
    }
}