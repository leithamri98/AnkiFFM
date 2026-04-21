package de.janki.api;

/**
 * Parsed track position information sent by the vehicle.
 *
 * roadPieceId: identifies the current track piece type/id (e.g. corner, straight, start, finish)
 * locationId: internal location marker from the vehicle (varies; can be used for lane/slot heuristics)
 * offset: position offset on the current piece (unit depends on firmware; useful relatively)
 */
public record TrackPosition(int roadPieceId, int locationId, float offset) {

  /**
   * Returns true if this position frame contains valid data.
   * 
   * @return true if the frame is valid and can be used
   */
  public boolean isValid() {
    // Invalid if roadPieceId and locationId are both 0
    return !(roadPieceId == 0 && locationId == 0);
  }
  
  /**
   * Return the high-level classification of the current track piece.
   * 
   * @return the RoadPieceType corresponding to roadPieceId()
   */
  public RoadPieceType pieceType() {
    return RoadPieceType.fromRoadPieceId(roadPieceId);
  }
}



