package ar.edu.utn.frc.tup.piii.shared.config;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.JwtBlacklistService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtTokenProvider;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import ar.edu.utn.frc.tup.piii.lobby.repository.GameRoomPlayerRepository;
import ar.edu.utn.frc.tup.piii.lobby.repository.GameRoomRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.autoconfigure.websocket.servlet.WebSocketServletAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Servidor embebido con el {@link WebSocketConfig} real y el broker simple de Spring,
 * sin base ni Redis. Los clientes hablan STOMP crudo por el transporte WebSocket de SockJS.
 */
@SpringBootTest(classes = WebSocketBrokerSecurityTest.App.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSocketBrokerSecurityTest {

    private static final long PLAYER = 1L;
    private static final long OUTSIDER = 3L;

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({
        ServletWebServerFactoryAutoConfiguration.class,
        DispatcherServletAutoConfiguration.class,
        WebMvcAutoConfiguration.class,
        WebSocketServletAutoConfiguration.class,
        JacksonAutoConfiguration.class
    })
    @Import(WebSocketConfig.class)
    static class App {
        @Bean
        GameRepository gameRepository() {
            GameRepository games = mock(GameRepository.class);
            when(games.findById(10L)).thenReturn(Optional.of(
                Game.builder().player1Id(PLAYER).player2Id(2L).build()));
            return games;
        }

        @Bean
        GameRoomRepository roomRepository() {
            return mock(GameRoomRepository.class);
        }

        @Bean
        GameRoomPlayerRepository roomPlayerRepository() {
            return mock(GameRoomPlayerRepository.class);
        }

        @Bean
        JwtTokenProvider jwtTokenProvider() {
            JwtTokenProvider jwt = mock(JwtTokenProvider.class);
            for (long id : new long[] {PLAYER, OUTSIDER}) {
                when(jwt.validateToken("token-" + id)).thenReturn(true);
                when(jwt.extractUserId("token-" + id)).thenReturn(id);
            }
            return jwt;
        }

        @Bean
        JwtBlacklistService jwtBlacklistService() {
            return mock(JwtBlacklistService.class);
        }

        @Bean
        UserRepository userRepository() {
            UserRepository users = mock(UserRepository.class);
            User user = mock(User.class);
            when(user.isEnabled()).thenReturn(true);
            when(users.findById(PLAYER)).thenReturn(Optional.of(user));
            when(users.findById(OUTSIDER)).thenReturn(Optional.of(user));
            return users;
        }
    }

    @LocalServerPort
    private int port;
    @Autowired
    private SimpMessagingTemplate template;
    @Autowired
    private SimpleBrokerMessageHandler broker;

    private final List<Client> clients = new ArrayList<>();

    @BeforeEach
    void noLeftovers() {
        await(() -> subscriptions("/topic/game/10") == 0);
    }

    @AfterEach
    void close() throws IOException {
        for (Client client : clients) client.session.close();
    }

    @Test
    void playerReceivesItsEventsAndAnotherUserDoesNot() throws Exception {
        Client player = connected(PLAYER);
        Client outsider = connected(OUTSIDER);
        player.subscribe("/topic/game/10");
        player.subscribe("/user/queue/game");
        outsider.subscribe("/user/queue/game");
        await(() -> subscriptions("/topic/game/10") == 1);
        awaitPrivateQueue(player, PLAYER);
        awaitPrivateQueue(outsider, OUTSIDER);

        template.convertAndSend("/topic/game/10", "public-event");
        template.convertAndSendToUser(String.valueOf(PLAYER), "/queue/game", "private-event");

        assertThat(List.of(player.next(), player.next()))
            .anyMatch(f -> f.contains("public-event"))
            .anyMatch(f -> f.contains("private-event"));
        assertThat(outsider.poll()).isNull();
    }

    @Test
    void wildcardSubscriptionReceivesNothing() throws Exception {
        for (String destination : List.of("/topic/game/*", "/queue/**", "/topic/**")) {
            Client outsider = connected(OUTSIDER);
            outsider.subscribe(destination);
            assertThat(outsider.next()).as(destination).startsWith("ERROR");
        }
    }

    @Test
    void clientCannotPublishIntoBrokerDestinations() throws Exception {
        Client player = connected(PLAYER);
        player.subscribe("/topic/game/10");
        await(() -> subscriptions("/topic/game/10") == 1);
        Client outsider = connected(OUTSIDER);

        outsider.frame("SEND\ndestination:/topic/game/10\n\nforged");

        assertThat(outsider.next()).startsWith("ERROR");
        assertThat(player.poll()).isNull();
    }

    @Test
    void stompFrameWithoutTokenDoesNotOpenASession() throws Exception {
        Client anonymous = open();
        anonymous.frame("STOMP\naccept-version:1.2\nheart-beat:0,0\n\n");
        assertThat(anonymous.next()).startsWith("ERROR");
    }

    /** Sondea la cola privada hasta que la suscripción esté activa y descarta los sondeos. */
    private void awaitPrivateQueue(Client client, long userId) throws InterruptedException {
        String frame = null;
        for (int attempt = 0; attempt < 50 && frame == null; attempt++) {
            template.convertAndSendToUser(String.valueOf(userId), "/queue/game", "probe");
            frame = client.frames.poll(100, TimeUnit.MILLISECONDS);
        }
        assertThat(frame).as("cola privada de " + userId).contains("probe");
        while (client.frames.poll(300, TimeUnit.MILLISECONDS) != null) {
            // descarta sondeos pendientes
        }
    }

    private int subscriptions(String destination) {
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor
            .create(SimpMessageType.MESSAGE);
        headers.setDestination(destination);
        return broker.getSubscriptionRegistry()
            .findSubscriptions(MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders()))
            .size();
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).isLessThan(deadline);
            Thread.onSpinWait();
        }
    }

    private Client open() throws Exception {
        Client client = new Client();
        client.session = new StandardWebSocketClient()
            .execute(client, "ws://localhost:" + port + "/ws/websocket")
            .get(5, TimeUnit.SECONDS);
        clients.add(client);
        return client;
    }

    private Client connected(long userId) throws Exception {
        Client client = open();
        client.frame("CONNECT\naccept-version:1.2\nheart-beat:0,0\nAuthorization:Bearer token-"
            + userId + "\n\n");
        assertThat(client.next()).startsWith("CONNECTED");
        return client;
    }

    private static final class Client extends TextWebSocketHandler {
        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        private WebSocketSession session;
        private int subscriptionId;

        @Override
        protected void handleTextMessage(WebSocketSession s, TextMessage message) {
            frames.add(message.getPayload());
        }

        void frame(String frame) throws IOException {
            session.sendMessage(new TextMessage(frame + "\0"));
        }

        void subscribe(String destination) throws IOException {
            frame("SUBSCRIBE\nid:sub-" + subscriptionId++ + "\ndestination:" + destination + "\n\n");
        }

        String next() throws InterruptedException {
            String frame = frames.poll(5, TimeUnit.SECONDS);
            assertThat(frame).as("frame esperado").isNotNull();
            return frame;
        }

        String poll() throws InterruptedException {
            return frames.poll(700, TimeUnit.MILLISECONDS);
        }
    }
}
