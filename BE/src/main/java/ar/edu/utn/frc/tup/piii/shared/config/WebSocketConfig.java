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
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.security.Principal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    /** Game channels ({@code /topic/game/{gameId}} and its chat); players of that game only. */
    private static final Pattern GAME_TOPIC_PATTERN =
        Pattern.compile("^/topic/game/(\\d+)(?:/chat)?$");
    /** Room channel; members of that room only. */
    private static final Pattern ROOM_TOPIC_PATTERN =
        Pattern.compile("^/topic/room/([A-Z0-9]{6})$");
    /** Per-user queues. The broker resolves them to the subscriber's own session. */
    private static final Set<String> USER_QUEUES = Set.of(
        "/user/queue/game",
        "/user/queue/social",
        "/user/queue/matchmaking",
        "/user/queue/errors");
    /** Destinations a client may SEND to: one entry per {@code @MessageMapping}. */
    private static final List<Pattern> APP_DESTINATIONS = List.of(
        Pattern.compile("^/app/presence/heartbeat$"),
        Pattern.compile("^/app/chat/\\d+/send$"));
    private static final String PRINCIPAL_ATTRIBUTE = "STOMP_PRINCIPAL";

    private final GameRepository gameRepository;
    private final GameRoomRepository roomRepository;
    private final GameRoomPlayerRepository roomPlayerRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtBlacklistService jwtBlacklistService;
    private final UserRepository userRepository;

    @Value("${codemon.cors.allowed-origins:http://localhost:8088}")
    private String allowedOrigins;

    public WebSocketConfig(GameRepository gameRepository,
                           GameRoomRepository roomRepository,
                           GameRoomPlayerRepository roomPlayerRepository,
                           JwtTokenProvider jwtTokenProvider,
                           JwtBlacklistService jwtBlacklistService,
                           UserRepository userRepository) {
        this.gameRepository = gameRepository;
        this.roomRepository = roomRepository;
        this.roomPlayerRepository = roomPlayerRepository;
        this.jwtTokenProvider = jwtTokenProvider;
        this.jwtBlacklistService = jwtBlacklistService;
        this.userRepository = userRepository;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        String[] origins = allowedOrigins.split(",");
        for (int i = 0; i < origins.length; i++) {
            origins[i] = origins[i].trim();
        }
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(origins)
                .withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(@NonNull ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
                enforceInboundRules(message);
                return message;
            }
        });
    }

    /**
     * Every client frame is checked: CONNECT/STOMP authenticate the session and anything
     * else, except DISCONNECT and heartbeats, requires that authenticated user.
     */
    private void enforceInboundRules(Message<?> message) {
        SimpMessageType type = SimpMessageHeaderAccessor.getMessageType(message.getHeaders());
        if (type == SimpMessageType.HEARTBEAT || type == SimpMessageType.DISCONNECT) {
            return;
        }
        StompHeaderAccessor accessor =
            MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            throw new MessagingException("Unsupported inbound message");
        }
        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command) || StompCommand.STOMP.equals(command)) {
            authenticateConnect(accessor);
            return;
        }
        Long userId = requireAuthenticatedUser(accessor);
        if (StompCommand.SUBSCRIBE.equals(command)) {
            enforceSubscription(accessor.getDestination(), userId);
        } else if (StompCommand.SEND.equals(command)) {
            enforceSendDestination(accessor.getDestination(), userId);
        }
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String authorization = accessor.getFirstNativeHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new MessagingException("Bearer token required on STOMP CONNECT");
        }
        String token = authorization.substring(7);
        if (!jwtTokenProvider.validateToken(token)
                || jwtBlacklistService.isBlacklisted(jwtTokenProvider.extractJti(token))) {
            throw new MessagingException("Invalid STOMP authentication token");
        }
        Long userId = jwtTokenProvider.extractUserId(token);
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new MessagingException("STOMP user not found"));
        if (!user.isEnabled()) {
            throw new MessagingException("Email not verified");
        }
        Authentication authentication = new UsernamePasswordAuthenticationToken(
            user, null, user.getAuthorities());
        UserIdPrincipal principal = new UserIdPrincipal(userId.toString(), authentication);
        accessor.setUser(principal);
        // SockJS HTTP transport leaves WebSocketSession.getPrincipal() = null because
        // authentication lives in the STOMP CONNECT frame, not in the HTTP handshake.
        // Spring does NOT copy accessor.getUser() back to WebSocketSession after preSend,
        // so subsequent frames may arrive with accessor.getUser() == null.
        // We store the principal in session attributes so requireAuthenticatedUser
        // can recover it for those frames.
        if (accessor.getSessionAttributes() != null) {
            accessor.getSessionAttributes().put(PRINCIPAL_ATTRIBUTE, principal);
        }
        log.debug("STOMP CONNECT authenticated user {}", userId);
    }

    /**
     * Closed list of subscribable destinations, matched literally. Anything else is
     * refused, including broker patterns and already-resolved {@code /queue/...} names.
     */
    private void enforceSubscription(String destination, Long userId) {
        if (destination != null) {
            if (USER_QUEUES.contains(destination)) {
                return;
            }
            Matcher gameMatcher = GAME_TOPIC_PATTERN.matcher(destination);
            if (gameMatcher.matches()) {
                enforceGameMembership(userId, destination, gameMatcher);
                return;
            }
            Matcher roomMatcher = ROOM_TOPIC_PATTERN.matcher(destination);
            if (roomMatcher.matches()) {
                enforceRoomMembership(userId, destination, roomMatcher.group(1));
                return;
            }
        }
        log.warn("STOMP SUBSCRIBE rejected: destination not allowed (user {})", userId);
        throw new MessagingException("Subscription denied for " + destination);
    }

    /** Clients only talk to application handlers; broker destinations are server-only. */
    private void enforceSendDestination(String destination, Long userId) {
        if (destination == null
                || APP_DESTINATIONS.stream().noneMatch(p -> p.matcher(destination).matches())) {
            log.warn("STOMP SEND rejected: destination not allowed (user {})", userId);
            throw new MessagingException("Send denied for " + destination);
        }
    }

    private void enforceGameMembership(Long userId,
                                       String destination,
                                       Matcher matcher) {
        Long gameId;
        try {
            gameId = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ex) {
            throw new MessagingException("Invalid game id in subscription: " + destination);
        }
        Optional<Game> game = gameRepository.findById(gameId);
        if (game.isEmpty()) {
            // Treat unknown games as a flat denial — disclosing existence via a
            // distinct error gives attackers an enumeration oracle.
            log.warn("STOMP SUBSCRIBE rejected: game {} not found (user {})", gameId, userId);
            throw new MessagingException("Subscription denied for " + destination);
        }
        Game g = game.get();
        boolean member = userId.equals(g.getPlayer1Id()) || userId.equals(g.getPlayer2Id());
        if (!member) {
            log.warn("STOMP SUBSCRIBE rejected: user {} is not a player of game {}", userId, gameId);
            throw new MessagingException("Subscription denied for " + destination);
        }
        log.debug("STOMP SUBSCRIBE accepted: user {} → game {}", userId, gameId);
    }

    private void enforceRoomMembership(Long userId,
                                       String destination,
                                       String roomCode) {
        Optional<GameRoom> room = roomRepository.findByRoomCode(roomCode);
        if (room.isEmpty()
                || !roomPlayerRepository.existsByRoomIdAndUserId(room.get().getId(), userId)) {
            log.warn("STOMP SUBSCRIBE rejected: user {} is not a member of room {}",
                userId, roomCode);
            throw new MessagingException("Subscription denied for " + destination);
        }
        log.debug("STOMP SUBSCRIBE accepted: user {} → room {}", userId, roomCode);
    }

    /**
     * Returns the id of the user authenticated by CONNECT/STOMP, or rejects the frame.
     * A principal coming from the HTTP handshake does not count.
     *
     * Spring may not copy the principal set via {@code accessor.setUser()} back into the
     * WebSocket session (SockJS HTTP transports), so it is recovered from the session
     * attributes and set on the frame for user-destination resolution.
     */
    private Long requireAuthenticatedUser(StompHeaderAccessor accessor) {
        Object stored = accessor.getSessionAttributes() == null
            ? null
            : accessor.getSessionAttributes().get(PRINCIPAL_ATTRIBUTE);
        Object candidate = stored != null ? stored : accessor.getUser();
        if (!(candidate instanceof UserIdPrincipal principal)) {
            log.warn("STOMP {} rejected: no authenticated user", accessor.getCommand());
            throw new MessagingException("Authentication required");
        }
        if (accessor.getUser() != principal && accessor.isMutable()) {
            accessor.setUser(principal);
        }
        return Long.parseLong(principal.getName());
    }

    /**
     * Lightweight Principal whose {@code getName()} returns the numeric user id.
     * Backed by the original {@link Authentication} so authorization checks downstream
     * can still read authorities via {@code SecurityContextHolder}.
     */
    private record UserIdPrincipal(String name, Authentication delegate) implements Principal {
        @Override
        public String getName() {
            return name;
        }
    }
}
