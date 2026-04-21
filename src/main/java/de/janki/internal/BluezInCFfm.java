package de.janki.internal;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.lang.invoke.MethodType;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;

import java.io.ByteArrayOutputStream;

/**
 * Shared FFM helpers for BluezInC FFM bindings 
 * Provides utilities for native symbol lookup, downcalls, upcalls, and C strings.
 */
final class BluezInCFfm {

  static final Linker LINKER = Linker.nativeLinker();               // Native linker used to create downcall and upcall method handles.
  static final SymbolLookup LOOKUP = SymbolLookup.loaderLookup();   // Symbol lookup for resolving native symbols provided by BluezInC.
  static final int G_BUS_TYPE_SYSTEM = 1;                           // Constant identifying the system D-Bus, used by BluezInC.

  /** Private constructor */
  private BluezInCFfm() {}

  /**
   * Creates a downcall method handle for a given native symbol.
   *
   * @param symbol name of the native function
   * @param fd     function descriptor describing the native signature
   * @return method handle bound to the native function
   * @throws IllegalStateException if the native symbol cannot be resolved
   */
  static MethodHandle downcall(String symbol, FunctionDescriptor fd) {

    // Provides utilities for native symbol lookup, downcalls, upcalls, and C strings.
    MemorySegment addr = LOOKUP.find(symbol).orElseThrow(() ->
        new IllegalStateException("Native symbol not found: " + symbol));
    
    // Create a Java MethodHandle bound to the native function
    return LINKER.downcallHandle(addr, fd);
  }

  /**
   * Looks up a static Java method and returns it as a MethodHandle.
   *
   * This is mainly used to bind Java callback methods that are
   * referenced from native code via FFM upcalls.
   *
   * @param owner class declaring the static method
   * @param name  method name
   * @param mt    method type describing the signature
   * @return method handle for the requested method
   */
  static MethodHandle mh(Class<?> owner, String name, MethodType mt) {
  try {
     // Find the static Java method used as a callback
    return MethodHandles.lookup().findStatic(owner, name, mt);
  } catch (NoSuchMethodException | IllegalAccessException e) {
    throw new RuntimeException("Cannot lookup " + owner.getName() + "." + name, e);
  }
}

 /**
   * Convert a Java String to a native null-terminated UTF-8 C string.
   *
   * @param arena memory arena used for allocation
   * @param s     Java string to convert
   * @return native memory segment containing the C string
   */
static MemorySegment cString(Arena arena, String s) {
  return arena.allocateFrom(s);
}

  /**
   * Converts a native null-terminated UTF-8 C string to a Java String.
   * 
   * @param cStringPtr the native pointer to the C string
   * @return the Java string, or null if the pointer is NULL
   */
static String readCStringUtf8(MemorySegment cStringPtr) {
    
    // Return null if the native pointer is NULL
    if (cStringPtr == MemorySegment.NULL) return null;

    // Create a view to avoid reading arbitrary memory
    MemorySegment view = cStringPtr.reinterpret(4096);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);

    // Read bytes until '\0' or the safety limit is reached
    for (long i = 0; i < 4096; i++) {
      
      // Stop at null terminator (end of C string)
      byte b = view.get(ValueLayout.JAVA_BYTE, i);
      if (b == 0) break;
      bytes.write(b);
    }
    // Convert collected UTF-8 bytes to a Java String
    return bytes.toString(StandardCharsets.UTF_8);
  }

}