package janki.internal;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

/**
 * Shared native/FFM helpers for BluezInC-based access (internal only).
 *
 * Purpose:
 * - Centralize Linker + SymbolLookup + downcall creation
 * - Reduce duplicated boilerplate across BincScanFfm and BincOverdriveFfm
 */
final class BluezInCNative {

  static final Linker LINKER = Linker.nativeLinker();
  static final SymbolLookup LOOKUP = SymbolLookup.loaderLookup();

  // Common constant (used by both Scan + Overdrive)
  static final int G_BUS_TYPE_SYSTEM = 1;

  private BluezInCNative() {}

  static MethodHandle downcall(String symbol, FunctionDescriptor fd) {
    MemorySegment addr = LOOKUP.find(symbol).orElseThrow(() ->
        new IllegalStateException("Native symbol not found: " + symbol));
    return LINKER.downcallHandle(addr, fd);
  }
}