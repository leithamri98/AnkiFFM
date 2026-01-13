package de.janki.api;

/**
 * High-level track position decoded from Anki Overdrive BLE notifications.
 *
 * Values are derived from position-related frames (e.g., msgId 0x27 / 0x29).
 */
public record TrackPosition(
    int roadPieceId,
    int locationId,
    int offset
) {}