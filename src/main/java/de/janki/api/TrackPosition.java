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
    // we observed "empty frames" as 0/0/65535
    return !(roadPieceId == 0 && locationId == 0 && offset == 0xFFFF);
  }

  public RoadPieceType pieceType() {
    return RoadPieceType.fromRoadPieceId(roadPieceId);
  }
}



