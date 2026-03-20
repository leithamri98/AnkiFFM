package de.janki.api;

/**
 * High-level classification of Anki Overdrive track pieces.
 * Mapping is based on commonly used ids (start/finish/corners/straights/intersection).
 */
public enum RoadPieceType {
  START,
  FINISH,
  STRAIGHT,
  CORNER,
  INTERSECTION,
  UNKNOWN;

  /**
   * Returns the RoadPieceType corresponding to the given road piece ID.
   * 
   * @param id the raw road piece ID reported by the vehicle
   * @return the corresponding RoadPieceType or UNKNOWN if the ID is not recognized
   */
  public static RoadPieceType fromRoadPieceId(int id) {
    return switch (id) {
      case 33 -> START;
      case 34 -> FINISH;
      case 36, 39, 40, 48, 51 -> STRAIGHT;
      case 17, 18, 20, 23, 24, 27 -> CORNER;
      case 10 -> INTERSECTION;
      default -> UNKNOWN;
    };
  }
}