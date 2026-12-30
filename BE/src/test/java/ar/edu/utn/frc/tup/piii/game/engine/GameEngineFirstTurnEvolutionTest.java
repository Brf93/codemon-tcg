package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.configs.GameEngineConfig;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.model.StatusCondition;
import ar.edu.utn.frc.tup.piii.game.engine.port.AttackEffectRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.EventPublisherPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.MatchClosurePort;
import ar.edu.utn.frc.tup.piii.game.engine.port.SnapshotRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.service.VictoryConditionChecker;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import ar.edu.utn.frc.tup.piii.shared.util.SecureRandomizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.integration.support.locks.LockRegistry;
import org.springframework.scheduling.TaskScheduler;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.Lock;

import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P1;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Neither player can evolve on their own first turn, whatever evolves the Pokemon. */
class GameEngineFirstTurnEvolutionTest {

    private static final String INKAY = "xy1-74";
    private static final String MALAMAR = "xy1-76";
    private static final String EVOSODA = "xy1-116";
    private static final String TOO_EARLY = "You cannot evolve on your first turn";

    private SnapshotRepositoryPort snapshotRepo;
    private GameRepository gameRepository;
    private GameEngine engine;
    private RealCardMatch match;

    @BeforeEach
    void setUp() {
        snapshotRepo = mock(SnapshotRepositoryPort.class);
        gameRepository = mock(GameRepository.class);
        LockRegistry lockRegistry = mock(LockRegistry.class);
        Lock lock = mock(Lock.class);
        when(lock.tryLock()).thenReturn(true);
        when(lockRegistry.obtain(anyString())).thenReturn(lock);
        engine = new GameEngine(
            new GameEngineConfig().cardHandlerRegistry(),
            snapshotRepo,
            mock(EventPublisherPort.class),
            lockRegistry,
            mock(AttackEffectRepositoryPort.class),
            mock(MatchClosurePort.class),
            gameRepository,
            mock(TaskScheduler.class),
            "test"
        );

        match = new RealCardMatch(INKAY, INKAY);
        match.ctx.setMatchType("PVP");
        Thread test = Thread.currentThread();
        // Like a real snapshot, the state is rebuilt from its name on every load.
        when(snapshotRepo.loadLatest(1L)).thenAnswer(call -> {
            if (Thread.currentThread() != test) {
                return Optional.empty();
            }
            match.ctx.setCurrentState(null);
            return Optional.of(match.ctx);
        });
        start();
    }

    @Test
    void theFirstPlayerCannotEvolveOnTheFirstTurn() {
        assertThat(evolve(P1).error()).isEqualTo(TOO_EARLY);
    }

    @Test
    void theSecondPlayerCannotEvolveOnItsFirstTurnEither() {
        endTurn(P1);

        assertThat(evolve(P2).error()).isEqualTo(TOO_EARLY);
        assertThat(board(P2).getActive().getCardId()).isEqualTo(INKAY);
    }

    @Test
    void bothCanEvolveFromTheirSecondTurn() {
        endTurn(P1);
        endTurn(P2);
        assertThat(evolve(P1).success()).isTrue();
        endTurn(P1);
        assertThat(evolve(P2).success()).isTrue();
    }

    @Test
    void upsideDownEvolutionWaitsForTheSecondTurnToo() {
        endTurn(P1);
        board(P2).getActive().getStatusConditions().add(StatusCondition.CONFUSED);
        board(P2).getDeck().add(MALAMAR);

        GameActionResult result = act(P2, ActionType.USE_ABILITY, null,
            board(P2).getActive().getInstanceId(), "Upside-Down Evolution", null);

        assertThat(result.error()).isEqualTo("Upside-Down Evolution: you cannot evolve on your first turn.");
        assertThat(match.ctx.getPendingChoice()).isNull();
    }

    @Test
    void evosodaWaitsForTheSecondTurn() {
        endTurn(P1);
        board(P2).getHand().add(EVOSODA);
        board(P2).getDeck().add(MALAMAR);

        GameActionResult result = act(P2, ActionType.PLAY_ITEM, EVOSODA, null, null,
            Map.of("selectedCardIds", List.of(MALAMAR)));

        assertThat(result.success()).isFalse();
        assertThat(board(P2).getActive().getCardId()).isEqualTo(INKAY);
    }

    @Test
    void megaEvolutionWaitsForTheSecondTurn() {
        endTurn(P1);
        InPlayPokemon venusaur = match.inPlay("xy1-1");
        venusaur.setTurnsInPlay(1);
        board(P2).getBench().add(venusaur);
        board(P2).getHand().add("xy1-2");

        GameActionResult result = act(P2, ActionType.EVOLVE_POKEMON, "xy1-2", venusaur.getInstanceId(), null, null);

        assertThat(result.error()).isEqualTo(TOO_EARLY);
    }

    @Test
    void theFirstTurnsStartAgainInSuddenDeath() {
        endTurn(P1);
        endTurn(P2);
        match.ctx.setRandomizer(new SecureRandomizer());
        for (Long player : List.of(P1, P2)) {
            // Dealing again needs the whole 60 card deck.
            PlayerBoard board = board(player);
            int held = board.getDeck().size() + board.getHand().size() + board.getPrizes().size() + 1;
            for (int i = held; i < 60; i++) {
                board.getDeck().add(RealCardMatch.energy("Water"));
            }
        }
        new VictoryConditionChecker().initiateSuddenDeath(match.ctx);
        start();

        assertThat(evolve(P1).error()).isEqualTo(TOO_EARLY);
        endTurn(P1);
        assertThat(evolve(P2).error()).isEqualTo(TOO_EARLY);
    }

    @Test
    void aFirstTurnThatTimedOutStillCounts() {
        Game game = Game.builder().id(1L).player1Id(P1).player2Id(P2).status("ACTIVE")
            .currentTurnPlayerId(P1).turnDeadlineAt(LocalDateTime.now().minusSeconds(1)).build();
        when(gameRepository.findById(1L)).thenReturn(Optional.of(game));
        when(gameRepository.findByStatusAndTurnDeadlineAtLessThanEqual(anyString(), any()))
            .thenReturn(List.of(game));

        engine.processTurnTimeouts();
        assertThat(evolve(P2).error()).isEqualTo(TOO_EARLY);
        endTurn(P2);

        assertThat(evolve(P1).success()).isTrue();
    }

    /** Puts one freshly placed Inkay on each side and lets player 1 start. */
    private void start() {
        for (Long player : List.of(P1, P2)) {
            InPlayPokemon inkay = match.inPlay(INKAY);
            inkay.setTurnsInPlay(0);
            PlayerBoard board = board(player);
            board.setActive(inkay);
            for (int i = 0; i < 5; i++) {
                board.getDeck().add(RealCardMatch.energy("Water"));
            }
            board.getHand().add(MALAMAR);
            board.setPrizesCount(6);
        }
        match.ctx.setCurrentStateName("AWAIT_FIRST_PLAYER_CHOICE");
        match.ctx.setCoinFlipWinnerId(P1);
        assertThat(act(P1, ActionType.CHOOSE_FIRST_PLAYER, null, null, null, Map.of("goesFirst", true)).success())
            .isTrue();
    }

    private PlayerBoard board(Long player) {
        return match.ctx.getPlayerBoard(player);
    }

    private GameActionResult evolve(Long player) {
        return act(player, ActionType.EVOLVE_POKEMON, MALAMAR, board(player).getActive().getInstanceId(), null, null);
    }

    private void endTurn(Long player) {
        assertThat(act(player, ActionType.END_TURN, null, null, null, null).success()).isTrue();
    }

    private GameActionResult act(Long player, ActionType type, String cardId, String target, String name,
                                 Map<String, Object> extra) {
        return engine.processAction(1L, player, new GameAction(type, player, cardId, target, name, extra));
    }
}
