package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.configs.GameEngineConfig;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.port.AttackEffectRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.EventPublisherPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.MatchClosurePort;
import ar.edu.utn.frc.tup.piii.game.engine.port.RandomizerPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.SnapshotRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import ar.edu.utn.frc.tup.piii.shared.exception.InvalidActionException;
import ar.edu.utn.frc.tup.piii.shared.exception.NotYourTurnException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.integration.support.locks.LockRegistry;
import org.springframework.scheduling.TaskScheduler;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.Lock;

import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P1;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P2;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.energy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** How the engine handles a card that stops the match to ask a player. */
class GameEngineChoiceTest {

    private static final String YVELTAL = "xy1-78";

    private SnapshotRepositoryPort snapshotRepo;
    private GameRepository gameRepository;
    private GameEngine engine;
    /** When set, every coin the engine flips shows this face. */
    private CoinResult coinFace;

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
        ) {
            @Override
            GameContext loadContext(Long gameId) {
                GameContext ctx = super.loadContext(gameId);
                if (coinFace != null) {
                    ctx.setRandomizer(alwaysShowing(coinFace));
                }
                return ctx;
            }
        };
    }

    @Test
    void onlyThePlayerWhoAnswersReceivesTheQuestion() {
        RealCardMatch match = saved(new RealCardMatch("xy1-19", YVELTAL), "PVP").attack("Charge Dash");

        GameStateDTO asked = engine.getState(1L, P1);
        GameStateDTO opponent = engine.getState(1L, P2);

        assertThat(asked.getPendingChoice()).isEqualTo(match.ctx.getPendingChoice());
        assertThat(opponent.getPendingChoice()).isNull();
        assertThat(opponent.getAwaitingChoicePlayerId()).isEqualTo(P1);
    }

    @Test
    void theBotAnswersTheHumansMentalTrashInTheSameAction() {
        RealCardMatch match = saved(new RealCardMatch("xy1-76", YVELTAL), "PVE");
        match.mine.getActive().getAttachedEnergies().add(energy("Darkness"));
        match.theirs.getHand().addAll(List.of(energy("Fire"), energy("Water"), energy("Grass")));

        coinFace = CoinResult.TAILS;

        GameActionResult result = engine.processAction(1L, P1,
            new GameAction(ActionType.DECLARE_ATTACK, P1, null, null, "Mental Trash", null));

        assertThat(result.success()).isTrue();
        assertThat(match.ctx.getPendingChoice()).isNull();
        assertThat(match.theirs.getDiscardPile())
            .containsExactlyInAnyOrder(energy("Fire"), energy("Water"), energy("Grass"));
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);
    }

    @Test
    void theBotAnswersTheHumansDriveOffInTheSameAction() {
        RealCardMatch match = saved(new RealCardMatch("xy1-103", YVELTAL), "PVE");
        InPlayPokemon benched = match.inPlay("xy1-3");
        match.theirs.getBench().add(benched);

        GameActionResult result = engine.processAction(1L, P1, driveOff(match));

        assertThat(result.success()).isTrue();
        assertThat(match.ctx.getPendingChoice()).isNull();
        assertThat(match.theirs.getActive()).isSameAs(benched);
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P1);
        engine.processAction(1L, P1, new GameAction(ActionType.END_TURN, P1, null, null, null, null));
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);
    }

    @Test
    void anExpiredTurnAnswersWithTheSuggestionAndKeepsAClock() {
        RealCardMatch match = saved(new RealCardMatch("xy1-76", YVELTAL), "PVP");
        match.theirs.getHand().addAll(List.of(energy("Fire"), energy("Water"), energy("Grass")));
        match.attack("Mental Trash", CoinResult.TAILS, CoinResult.TAILS, CoinResult.HEADS, CoinResult.HEADS);
        List<String> suggested = match.ctx.getPendingChoice().getSuggested().stream()
            .map(id -> match.ctx.getPendingChoice().option(id).getCardId()).toList();
        Game game = Game.builder()
            .id(1L).player1Id(P1).player2Id(P2).status("ACTIVE").currentTurnPlayerId(P1)
            .turnDeadlineAt(LocalDateTime.now().minusSeconds(1))
            .consecutiveTimeoutsP2(1)
            .build();
        when(gameRepository.findById(1L)).thenReturn(Optional.of(game));
        when(gameRepository.findByStatusAndTurnDeadlineAtLessThanEqual(anyString(), any()))
            .thenReturn(List.of(game));
        match.ctx.setTurnStartedAt(Instant.now().minusSeconds(120));

        engine.processTurnTimeouts();

        assertThat(match.ctx.getPendingChoice()).isNull();
        assertThat(match.theirs.getDiscardPile()).containsExactlyInAnyOrderElementsOf(suggested);
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);
        assertThat(game.getTurnDeadlineAt()).isAfter(LocalDateTime.now());
        assertThat(game.getNextTimeoutAt()).isAfter(LocalDateTime.now());
        assertThat(game.getConsecutiveTimeoutsP2()).as("an automatic answer is not a move").isEqualTo(1);
    }

    @Test
    void nothingElseIsAcceptedWhileAChoiceIsPending() {
        RealCardMatch match = saved(new RealCardMatch("xy1-19", YVELTAL), "PVP").attack("Charge Dash");

        for (ActionType type : ActionType.values()) {
            if (type == ActionType.SELECT_CHOICE || type == ActionType.CONCEDE) {
                continue;
            }
            assertThatThrownBy(() -> engine.processAction(1L, P1, new GameAction(type, P1, null, null, null, null)))
                .as("%s", type)
                .isInstanceOf(InvalidActionException.class)
                .hasMessageMatching("Must choose .* first");
        }
        assertThatThrownBy(() -> engine.processAction(1L, P2,
                new GameAction(ActionType.END_TURN, P2, null, null, null, null)))
            .isInstanceOf(NotYourTurnException.class);
        assertThat(match.ctx.getPendingChoice()).isNotNull();
    }

    /** Serves the match as the saved snapshot, only to this thread: the asynchronous bot turn finds nothing. */
    private RealCardMatch saved(RealCardMatch match, String matchType) {
        Thread test = Thread.currentThread();
        match.ctx.setMatchType(matchType);
        when(snapshotRepo.loadLatest(1L)).thenAnswer(call ->
            Thread.currentThread() == test ? Optional.of(match.ctx) : Optional.empty());
        return match;
    }

    private static RandomizerPort alwaysShowing(CoinResult face) {
        return new RandomizerPort() {
            @Override public void shuffle(List<?> list) { }
            @Override public CoinResult flipCoin() {
                return face;
            }
        };
    }

    private static GameAction driveOff(RealCardMatch match) {
        return new GameAction(ActionType.USE_ABILITY, P1, null,
            match.mine.getActive().getInstanceId(), "Drive Off", null);
    }
}
