package de.janki.api;

/**
 * Represents a single light channel configuration for the
 * Anki Overdrive lights pattern command (message ID {@code 0x33}).
 *
 * <p>Each configuration specifies a target light channel, a visual
 * effect, intensity boundaries, and a cycle frequency.</p>
 *
 * @param channel       the target light channel (see CHANNEL_* constants)
 * @param effect        the visual effect (see EFFECT_* constants)
 * @param start         the starting intensity (0–14)
 * @param end           the ending intensity (0–14)
 * @param cyclesPerMin  the number of effect cycles per minute (0–11)
 */
public record LightConfig(int channel, int effect,int start, int end, int cyclesPerMin) {

    // Red engine light channel. 
    public static final int CHANNEL_RED    = 0;

    // Tail light channel. 
    public static final int CHANNEL_TAIL   = 1;

    // Blue engine light channel.
    public static final int CHANNEL_BLUE   = 2;

    // Green engine light channel. 
    public static final int CHANNEL_GREEN  = 3;

    // Front-left light channel. 
    public static final int CHANNEL_FRONTL = 4;

    // Front-right light channel. 
    public static final int CHANNEL_FRONTR = 5;

    // -------------------------------------------------------
    // Effect constants (from protocol.h)
    // -------------------------------------------------------

    // Steady light – intensity held at value. 
    public static final int EFFECT_STEADY = 0;

    // Fade - intensity transitions from start to end
    public static final int EFFECT_FADE   = 1;

    // Throb – intensity fades from start to end and back to start.
    public static final int EFFECT_THROB  = 2;

    // Flash – LED turns on between time start and time end inclusive.
    public static final int EFFECT_FLASH  = 3;

    // Random - LED flashes erratically, ignoring start/end values. 
    public static final int EFFECT_RANDOM = 4;
}
