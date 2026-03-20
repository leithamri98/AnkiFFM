package de.janki.api;

/**
 * Parsed track position information sent by the vehicle.
 *
 * roadPieceId: identifies the current track piece type/id (e.g. corner, straight, start, finish)
 * locationId: internal location marker from the vehicle (varies; can be used for lane/slot heuristics)
 * offset: position offset on the current piece (unit depends on firmware; useful relatively)
 */
public record TrackPosition(int roadPieceId, int locationId, int offset) {

  /**
   * Returns true if this position frame contains valid data.
   * 
   * @return true if the frame is valid and can be used
   */
  public boolean isValid() {
    // Ungültig wenn roadPieceId und locationId beide 0 sind
    return !(roadPieceId == 0 && locationId == 0);
  }
  
  /**
   * Return the high-level classification o the current track piece.
   * 
   * @return the RoadPieceType correspnding to roadPieceId()
   */
  public RoadPieceType pieceType() {
    return RoadPieceType.fromRoadPieceId(roadPieceId);
  }
}



