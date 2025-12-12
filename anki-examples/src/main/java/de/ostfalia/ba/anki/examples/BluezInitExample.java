package de.ostfalia.ba.anki.examples;

import de.ostfalia.ba.anki.ffm.BluezIncNative;

public class BluezInitExample {

    public static void main(String[] args) {
        System.out.println("Calling anki_init() via FFM...");
        BluezIncNative.initLibrary();
        System.out.println("anki_init() call finished.");
    }
}
