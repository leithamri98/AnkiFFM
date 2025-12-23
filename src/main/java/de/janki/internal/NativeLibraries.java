package de.janki.internal;

//Loads the native libraries required for Bluetooth communication 

public final class NativeLibraries {
  private static volatile boolean loaded;

  private NativeLibraries() {
    
  }

  public static void loadBluezInc() {
    if (loaded) return;
    synchronized (NativeLibraries.class) {
      if (loaded) return;

      try {
        // BluezInC is installed here on my system
        System.load("/usr/local/lib/libBinc.so");

        // GLib / GIO kommen aus Systempfaden
        System.loadLibrary("gio-2.0");
        System.loadLibrary("glib-2.0");

      } catch (UnsatisfiedLinkError e) {
        String hint = """
          Konnte native Libraries nicht laden.

          Erwartet:
            - /usr/local/lib/libBinc.so (BluezInC)
            - libgio-2.0.so (GIO / DBus)
            - libglib-2.0.so (GLib)

          Prüfe:
            ls -l /usr/local/lib/libBinc.so
            ldconfig -p | grep -i gio-2.0
            ldconfig -p | grep -i glib-2.0
          """;
        throw new IllegalStateException(hint + "\nOriginal: " + e.getMessage(), e);
      }

      loaded = true;
    }
}
}