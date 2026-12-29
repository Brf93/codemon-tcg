package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.cards.CardHandlerRegistry;
import ar.edu.utn.frc.tup.piii.game.engine.model.GameBoard;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.port.AttackEffectRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.EventPublisherPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.MatchClosurePort;
import ar.edu.utn.frc.tup.piii.game.engine.port.SnapshotRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import org.junit.jupiter.api.Test;
import org.springframework.integration.support.locks.LockRegistry;
import org.springframework.scheduling.TaskScheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** El estado que recibe un jugador lleva la composición de su mazo, no el orden de robo. */
class GameEngineDeckPrivacyTest {

    private static final List<String> DECK =
        List.of("c09", "c03", "c12", "c01", "c07", "c11", "c05", "c10", "c02", "c08", "c04", "c06");

    private final SnapshotRepositoryPort snapshots = mock(SnapshotRepositoryPort.class);
    private final GameEngine engine = new GameEngine(
        new CardHandlerRegistry(List.of()), snapshots, mock(EventPublisherPort.class),
        mock(LockRegistry.class), mock(AttackEffectRepositoryPort.class),
        mock(MatchClosurePort.class), mock(GameRepository.class), mock(TaskScheduler.class), "test");

    private GameContext context(List<String> hand, long turnPlayer) {
        Card greatBall = new Card();
        greatBall.setId("gb");
        greatBall.setName("Great Ball");
        greatBall.setSupertype("Trainer");
        GameContext ctx = GameContext.builder()
            .gameId(1L).player1Id(1L).player2Id(2L).matchType("PVP")
            .currentTurnPlayerId(turnPlayer).turnNumber(1).currentStateName("MAIN_PHASE")
            .cardLookup(Map.of("gb", greatBall))
            .board(GameBoard.builder()
                .player1Board(PlayerBoard.builder().userId(1L)
                    .hand(new ArrayList<>(hand)).deck(new ArrayList<>(DECK)).build())
                .player2Board(PlayerBoard.builder().userId(2L)
                    .hand(new ArrayList<>()).deck(new ArrayList<>(DECK)).build())
                .build())
            .build();
        when(snapshots.loadLatest(1L)).thenReturn(Optional.of(ctx));
        return ctx;
    }

    @Test
    void ownDeckIsSentWithoutDrawOrderAndStoredDeckKeepsIt() {
        GameContext ctx = context(List.of(), 1L);

        GameStateDTO dto = engine.getState(1L, 1L);

        assertThat(dto.getPlayer1().getDeck()).containsExactlyElementsOf(DECK.stream().sorted().toList());
        assertThat(dto.getPlayer1().getDeckSize()).isEqualTo(DECK.size());
        assertThat(dto.getPlayer2().getDeck()).isNull();
        assertThat(ctx.getPlayerBoard(1L).getDeck()).containsExactlyElementsOf(DECK);
    }

    @Test
    void secondPlayerAlsoGetsItsDeckWithoutDrawOrder() {
        context(List.of(), 1L);

        GameStateDTO dto = engine.getState(1L, 2L);

        assertThat(dto.getPlayer2().getDeck()).containsExactlyElementsOf(DECK.stream().sorted().toList());
        assertThat(dto.getPlayer1().getDeck()).isNull();
    }

    /** Great Ball elige entre las 7 de arriba: esas van primero, también sin orden entre sí. */
    @Test
    void withGreatBallInHandTheFirstSevenAreTheTopSevenWithoutOrder() {
        context(List.of("gb"), 1L);

        List<String> sent = engine.getState(1L, 1L).getPlayer1().getDeck();

        assertThat(sent.subList(0, 7))
            .containsExactlyElementsOf(DECK.subList(0, 7).stream().sorted().toList());
        assertThat(sent.subList(7, sent.size()))
            .containsExactlyElementsOf(DECK.subList(7, DECK.size()).stream().sorted().toList());
    }

    @Test
    void greatBallOutsideOwnTurnDoesNotExposeTheTopSeven() {
        context(List.of("gb"), 2L);

        List<String> sent = engine.getState(1L, 1L).getPlayer1().getDeck();

        assertThat(sent).containsExactlyElementsOf(DECK.stream().sorted().toList());
    }
}
