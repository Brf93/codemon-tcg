package ar.edu.utn.frc.tup.piii.shared.config;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.JwtBlacklistService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtTokenProvider;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import ar.edu.utn.frc.tup.piii.lobby.entity.GameRoom;
import ar.edu.utn.frc.tup.piii.lobby.repository.GameRoomPlayerRepository;
import ar.edu.utn.frc.tup.piii.lobby.repository.GameRoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Reglas del canal de entrada STOMP: autenticación, suscripciones y envíos. */
class WebSocketSecurityInterceptorTest {

    private static final long PLAYER = 7L;

    private final GameRepository games = mock(GameRepository.class);
    private final GameRoomRepository rooms = mock(GameRoomRepository.class);
    private final GameRoomPlayerRepository roomPlayers = mock(GameRoomPlayerRepository.class);
    private final JwtTokenProvider jwt = mock(JwtTokenProvider.class);
    private final UserRepository users = mock(UserRepository.class);

    private final Map<String, Object> session = new HashMap<>();
    private ChannelInterceptor interceptor;

    private static final class ExposedRegistration extends ChannelRegistration {
        List<ChannelInterceptor> registered() {
            return getInterceptors();
        }
    }

    @BeforeEach
    void setUp() {
        ExposedRegistration registration = new ExposedRegistration();
        new WebSocketConfig(games, rooms, roomPlayers, jwt, mock(JwtBlacklistService.class), users)
            .configureClientInboundChannel(registration);
        interceptor = registration.registered().get(0);

        when(jwt.validateToken("ok")).thenReturn(true);
        when(jwt.extractUserId("ok")).thenReturn(PLAYER);
        User player = mock(User.class);
        when(player.isEnabled()).thenReturn(true);
        when(users.findById(PLAYER)).thenReturn(Optional.of(player));

        when(games.findById(1L)).thenReturn(Optional.of(
            Game.builder().player1Id(PLAYER).player2Id(8L).build()));
        when(games.findById(2L)).thenReturn(Optional.of(
            Game.builder().player1Id(20L).player2Id(21L).build()));
        GameRoom room = mock(GameRoom.class);
        when(room.getId()).thenReturn(5L);
        when(rooms.findByRoomCode("ABC123")).thenReturn(Optional.of(room));
        when(roomPlayers.existsByRoomIdAndUserId(5L, PLAYER)).thenReturn(true);
    }

    private void send(StompCommand command, String destination, String token, Principal user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setSessionAttributes(session);
        accessor.setLeaveMutable(true);
        if (destination != null) accessor.setDestination(destination);
        if (token != null) accessor.setNativeHeader("Authorization", "Bearer " + token);
        if (user != null) accessor.setUser(user);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
        interceptor.preSend(message, mock(MessageChannel.class));
    }

    private void connect() {
        send(StompCommand.CONNECT, null, "ok", null);
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = {"CONNECT", "STOMP"})
    void connectionWithoutTokenIsRejected(StompCommand command) {
        assertThatThrownBy(() -> send(command, null, null, null)).isInstanceOf(MessagingException.class);
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = {"CONNECT", "STOMP"})
    void accountWithoutVerifiedEmailIsRejected(StompCommand command) {
        when(users.findById(PLAYER)).thenReturn(Optional.of(User.builder().id(PLAYER).emailVerified(false).build()));
        assertThatThrownBy(() -> send(command, null, "ok", null)).isInstanceOf(MessagingException.class);
    }

    @Test
    void stompCommandWithTokenAuthenticatesTheSession() {
        send(StompCommand.STOMP, null, "ok", null);
        send(StompCommand.SUBSCRIBE, "/topic/game/1", null, null);
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class,
        names = {"SUBSCRIBE", "UNSUBSCRIBE", "SEND", "ACK", "NACK", "BEGIN", "COMMIT", "ABORT"})
    void frameWithoutAuthenticatedUserIsRejected(StompCommand command) {
        assertThatThrownBy(() -> send(command, "/user/queue/game", null, null))
            .isInstanceOf(MessagingException.class);
    }

    @Test
    void principalNotIssuedByStompAuthenticationIsRejected() {
        Principal handshake = () -> "7";
        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, "/topic/game/1", null, handshake))
            .isInstanceOf(MessagingException.class);
    }

    @Test
    void disconnectAndHeartbeatDoNotNeedAUser() {
        send(StompCommand.DISCONNECT, null, null, null);
        interceptor.preSend(
            MessageBuilder.createMessage(new byte[] {'\n'},
                StompHeaderAccessor.createForHeartbeat().getMessageHeaders()),
            mock(MessageChannel.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/topic/game/1", "/topic/game/1/chat", "/topic/room/ABC123",
        "/user/queue/game", "/user/queue/social", "/user/queue/errors", "/user/queue/matchmaking"
    })
    void knownSubscriptionsAreAccepted(String destination) {
        connect();
        send(StompCommand.SUBSCRIBE, destination, null, null);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "/topic/game/*", "/topic/game/**", "/topic/game/{id}", "/topic/game/?", "/topic/**", "/**",
        "/topic/game/1*", "/topic/game/1/**", "/topic/game/1/", "/topic/game/2", "/topic/game/2/chat",
        "/topic/game/99999999999999999999", "/topic/room/*", "/topic/room/ZZZ999", "/topic/other",
        "/queue/**", "/queue/*", "/queue/game-userabc123", "/queue/game", "/user/queue/**",
        "/user/queue/*", "/user/8/queue/game", "/user/queue/other", "/app/presence/heartbeat"
    })
    void anyOtherSubscriptionIsRejected(String destination) {
        connect();
        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, destination, null, null))
            .isInstanceOf(MessagingException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "/topic/game/1", "/topic/game/1/chat", "/topic/room/ABC123", "/queue/game-userabc123",
        "/user/8/queue/game", "/user/queue/social", "/app/unknown", "/app/chat/*/send",
        "/app/chat/1/send/x", "/app/presence/**"
    })
    void sendOutsideApplicationMappingsIsRejected(String destination) {
        connect();
        assertThatThrownBy(() -> send(StompCommand.SEND, destination, null, null))
            .isInstanceOf(MessagingException.class);
    }

    /** Todo {@code @MessageMapping} del proyecto tiene que poder recibir envíos. */
    @Test
    void everyMessageMappingIsReachable() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner =
            new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        List<String> destinations = new ArrayList<>();
        for (var definition : scanner.findCandidateComponents("ar.edu.utn.frc.tup.piii")) {
            for (var method : Class.forName(definition.getBeanClassName()).getDeclaredMethods()) {
                MessageMapping mapping = method.getAnnotation(MessageMapping.class);
                if (mapping == null) continue;
                for (String path : mapping.value()) {
                    destinations.add("/app" + path.replaceAll("\\{[^}]+}", "12"));
                }
            }
        }
        assertThat(destinations).isNotEmpty();
        connect();
        destinations.forEach(d -> send(StompCommand.SEND, d, null, null));
    }
}
