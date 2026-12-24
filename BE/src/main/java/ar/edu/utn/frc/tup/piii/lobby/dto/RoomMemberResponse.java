package ar.edu.utn.frc.tup.piii.lobby.dto;

public record RoomMemberResponse(
    Long userId,
    String username,
    boolean ready
) {}
