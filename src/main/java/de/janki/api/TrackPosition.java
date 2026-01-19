package de.janki.api;

import java.util.Set;

/**
 * Parsed track position information sent by the vehicle.
 *
 * roadPieceId: identifies the current track piece type/id (e.g. corner, straight, start, finish)
 * locationId: internal location marker from the vehicle (varies; can be used for lane/slot heuristics)
 * offset: position offset on the current piece (unit depends on firmware; useful relatively)
 */
public record TrackPosition(int roadPieceId, int locationId, int offset) {

  public boolean isValid() {
    // observed invalid/empty frames
    return !((roadPieceId == 0 && locationId == 0 && offset == 0xFFFF)
          || (roadPieceId == 0 && locationId == 0 && offset == 0));
  }
  
  public RoadPieceType pieceType() {
    return RoadPieceType.fromRoadPieceId(roadPieceId);
  }
}



