package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.configs.GameEngineConfig;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingDeckSearch;
import ar.edu.utn.frc.tup.piii.game.engine.port.AttackEffectRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.EventPublisherPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.MatchClosurePort;
import ar.edu.utn.frc.tup.piii.game.engine.port.SnapshotRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.state.GameState;
import ar.edu.utn.frc.tup.piii.game.engine.state.PendingMulliganReveal;
import ar.edu.utn.frc.tup.piii.game.engine.state.SetupSubPhase;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.integration.support.locks.LockRegistry;
import org.springframework.scheduling.TaskScheduler;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.Lock;

import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P1;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P2;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.energy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Time runs out while the match waits for somebody: it must go on and keep a clock. */
class GameEngineTimeoutTest {

    private SnapshotRepositoryPort snapshotRepo;
    private GameEngine engine;
    private Game game;

    @BeforeEach
    void setUp() {
        snapshotRepo = mock(SnapshotRepositoryPort.class);
        GameRepository gameRepository = mock(GameRepository.class);
        LockRegistry lockRegistry = mock(LockRegistry.class);
        Lock lock = mock(Lock.class);
        when(lock.tryLock()).thenReturn(true);
        when(lockRegistry.obtain(anyString())).thenReturn(lock);

        game = Game.builder()
            .id(1L).player1Id(P1).player2Id(P2).status("ACTIVE").currentTurnPlayerId(P1)
            .consecutiveTimeoutsP1(0).consecutiveTimeoutsP2(0)
            .build();
        when(gameRepository.findById(1L)).thenReturn(Optional.of(game));
        when(gameRepository.findByStatusAndTurnDeadlineAtLessThanEqual(anyString(), any()))
            .thenAnswer(call -> expired(game.getTurnDeadlineAt()));
        when(gameRepository.findByStatusAndNextTimeoutAtLessThanEqual(anyString(), any()))
            .thenAnswer(call -> expired(game.getNextTimeoutAt()));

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
    }

    @Test
    void benchTargetsArePickedByLowestHpAndTheTurnPasses() {
        RealCardMatch match = saved(new RealCardMatch("xy1-30", "xy1-78"));
        InPlayPokemon healthy = bench(match, P2, "xy1-78");
        InPlayPokemon hurt = bench(match, P2, "xy1-3");
        InPlayPokemon weak = bench(match, P2, "xy1-3");
        hurt.applyDamage(hurt.getMaxHp() - 40);
        weak.applyDamage(weak.getMaxHp() - 40);
        match.attack("Hydro Bombard");
        assertThat(match.ctx.isAwaitingBenchSelection()).isTrue();

        expire();

        assertThat(healthy.getDamage()).isZero();
        assertThat(hurt.getCurrentHp()).isEqualTo(10);
        assertThat(weak.getCurrentHp()).isEqualTo(10);
        assertTurnPassed(match);
        assertCounters(1, 0);
    }

    @Test
    void energiesAreAttachedAndTheTurnPasses() {
        RealCardMatch match = saved(new RealCardMatch("xy1-35", "xy1-78"));
        InPlayPokemon benched = bench(match, P1, "xy1-3");
        match.mine.getDiscardPile().add(energy("Water"));
        match.attack("Seafaring", CoinResult.HEADS, CoinResult.HEADS, CoinResult.HEADS);
        assertThat(match.ctx.isAwaitingAttachSelection()).isTrue();
        game.setConsecutiveTimeoutsP1(1);

        expire();

        assertThat(benched.getAttachedEnergies()).containsExactly(energy("Water"));
        assertTurnPassed(match);
        assertCounters(2, 0);
    }

    @Test
    void theEnergyMoveIsMadeAndTheTurnPasses() {
        RealCardMatch match = saved(new RealCardMatch("xy1-79", "xy1-78"));
        InPlayPokemon benched = bench(match, P1, "xy1-3");
        match.attack("Y Cyclone");
        assertThat(match.ctx.isAwaitingEnergyMoveSelection()).isTrue();

        expire();

        assertThat(benched.getAttachedEnergies()).hasSize(1);
        assertTurnPassed(match);
        assertCounters(1, 0);
    }

    @Test
    void theDeckSearchTakesTheFirstValidCardAndTheTurnPasses() {
        RealCardMatch match = saved(new RealCardMatch("xy1-9", "xy1-78"));
        match.mine.getDeck().add("xy1-3");
        match.ctx.setCurrentStateName("ATTACK_PHASE");
        match.ctx.setCurrentState(null);
        match.ctx.setAwaitingDeckSearchSelection(true);
        match.ctx.setAwaitingDeckSearchPlayerId(P1);
        match.ctx.setPendingDeckSearch(PendingDeckSearch.builder()
            .attackName("Pheromotion").eligibleCardIds(List.of("xy1-3")).shuffleAfter(true).build());

        expire();

        assertThat(match.mine.getHand()).contains("xy1-3");
        assertTurnPassed(match);
        assertCounters(1, 0);
    }

    @Test
    void bothSwitchesAreMadeAndOnlyTheAbsentCurrentPlayerIsCounted() {
        RealCardMatch match = saved(new RealCardMatch("xy1-29", "xy1-78"));
        InPlayPokemon mine = bench(match, P1, "xy1-3");
        InPlayPokemon theirs = bench(match, P2, "xy1-3");
        match.attack("Rapid Spin");
        assertThat(match.ctx.isAwaitingSwitchSelection()).isTrue();

        expire();

        assertThat(match.mine.getActive()).isSameAs(mine);
        assertThat(match.ctx.getAwaitingSwitchPlayerId()).isEqualTo(P2);
        assertFreshClock();

        expire();

        assertThat(match.theirs.getActive()).isSameAs(theirs);
        assertTurnPassed(match);
        assertCounters(1, 0);
    }

    @Test
    void thePrizeIsTakenAndTheOpponentGetsAFullClockToReplace() {
        RealCardMatch match = knockOutByAttack();

        expire();

        assertThat(match.mine.getPrizesCount()).isEqualTo(5);
        assertThat(match.ctx.getAwaitingReplacementPlayerId()).isEqualTo(P2);
        assertFreshClock();
        assertCounters(1, 0);
    }

    @Test
    void anAbsentOpponentGetsAReplacementAndThePresentPlayerIsNotCounted() {
        RealCardMatch match = knockOutByAttack();
        InPlayPokemon first = match.theirs.getBench().get(0);
        act(P1, ActionType.TAKE_PRIZE);
        assertFreshClock();

        expire();

        assertThat(match.theirs.getActive()).isSameAs(first);
        assertTurnPassed(match);
        assertCounters(0, 0);
    }

    @Test
    void prizesOwedToBothPlayersAreAllTaken() {
        RealCardMatch match = knockOutByAttack();
        match.ctx.queuePrizeTaking(P2, 1);

        expire();
        assertThat(match.ctx.getAwaitingPrizePlayerId()).isEqualTo(P2);
        assertFreshClock();
        expire();
        assertThat(match.theirs.getPrizesCount()).isEqualTo(5);
        assertThat(match.theirs.getActive()).as("P2 also owed the replacement").isNotNull();

        assertTurnPassed(match);
        assertCounters(1, 0);
    }

    @Test
    void afterAnAbilityKnockOutEachPlayerAnswersWithItsOwnClock() {
        RealCardMatch match = saved(new RealCardMatch("xy1-41", "xy1-78"));
        match.mine.getHand().add(energy("Water"));
        match.theirs.getActive().applyDamage(match.theirs.getActive().getMaxHp() - 30);
        InPlayPokemon benched = bench(match, P2, "xy1-3");
        engine.processAction(1L, P1, new GameAction(ActionType.USE_ABILITY, P1, null,
            match.mine.getActive().getInstanceId(), "Water Shuriken", null));
        engine.processAction(1L, P1, new GameAction(ActionType.SELECT_CHOICE, P1, null, null, null,
            Map.of("selectedOptionIds", List.of(match.theirs.getActive().getInstanceId()))));
        assertThat(match.ctx.isAwaitingPrize()).isTrue();

        act(P1, ActionType.TAKE_PRIZE);
        match.ctx.setTurnStartedAt(Instant.now().minusSeconds(120));
        expire();

        assertThat(match.theirs.getActive()).isSameAs(benched);
        assertThat(match.ctx.getCurrentTurnPlayerId()).as("P1 keeps the turn").isEqualTo(P1);
        assertFreshClock();
        assertCounters(0, 0);
    }

    @Test
    void anAbsentPlayerAfterAnAbilityKnockOutDoesNotHangTheMatch() {
        RealCardMatch match = saved(new RealCardMatch("xy1-41", "xy1-78"));
        bench(match, P2, "xy1-3");
        match.theirs.setActive(null);
        match.ctx.queuePrizeTaking(P1, 1);
        match.ctx.queuePendingReplacement(P2);

        expire();
        assertThat(match.ctx.getAwaitingReplacementPlayerId()).isEqualTo(P2);
        assertFreshClock();
        expire();

        assertThat(match.theirs.getActive()).isNotNull();
        assertFreshClock();
        assertCounters(1, 0);
    }

    @Test
    void theThirdTimeoutConcedesWhileSomethingIsPending() {
        RealCardMatch match = knockOutByAttack();
        game.setConsecutiveTimeoutsP1(2);

        expire();

        assertThat(match.ctx.getWinnerId()).isEqualTo(P2);
    }

    @Test
    void aRejectedAutomaticActionKeepsAClock() {
        RealCardMatch match = saved(new RealCardMatch("xy1-30", "xy1-78"));
        match.ctx.setAwaitingBenchSelection(true);
        match.ctx.setAwaitingBenchSelectionPlayerId(P1);

        expire();

        assertThat(game.getNextTimeoutAt()).isAfter(LocalDateTime.now());
    }

    @Test
    void aDisconnectedOpponentLosesInsteadOfThePresentPlayer() {
        RealCardMatch match = knockOutByAttack();
        game.setDisconnectedPlayerId(P2);
        game.setDisconnectStartedAt(LocalDateTime.now().minusMinutes(10));
        game.setNextTimeoutAt(LocalDateTime.now().minusSeconds(1));
        game.setTurnDeadlineAt(null);

        engine.processTurnTimeouts();

        assertThat(match.ctx.getWinnerId()).isEqualTo(P1);
    }

    @Test
    void reconnectingWhileItIsNotYourTurnRestoresTheClock() {
        game.setDisconnectedPlayerId(P2);
        game.setNextTimeoutAt(LocalDateTime.now().plusSeconds(2));

        engine.handleReconnection(1L, P2);

        assertThat(game.getNextTimeoutAt()).isAfter(LocalDateTime.now().plusSeconds(60));
    }

    @Test
    void theAutomaticMulliganAckDoesNotResetTheCounter() {
        RealCardMatch match = saved(new RealCardMatch("xy1-30", "xy1-78"));
        match.ctx.setCurrentStateName("SETUP");
        GameState setup = mock(GameState.class);
        doAnswer(call -> {
            match.ctx.setLastResult(GameActionResult.success(List.of()));
            return null;
        }).when(setup).handleAction(any(), any());
        match.ctx.setCurrentState(setup);
        match.ctx.setSetupSubPhase(SetupSubPhase.MULLIGAN_REVEAL_PENDING);
        match.ctx.setPendingMulliganReveals(new HashMap<>(Map.of(P1, PendingMulliganReveal.builder()
            .revealId("r").playerId(P1).build())));
        game.setConsecutiveTimeoutsP2(2);

        engine.processMulliganTimeout(1L, "r");

        assertCounters(0, 2);
    }

    /** P1 knocks out the Active with an attack and owes a prize; P2 will owe a replacement. */
    private RealCardMatch knockOutByAttack() {
        RealCardMatch match = saved(new RealCardMatch("xy1-29", "xy1-78"));
        match.theirs.getActive().applyDamage(match.theirs.getActive().getMaxHp() - 10);
        bench(match, P2, "xy1-3");
        match.attack("Rapid Spin");
        assertThat(match.ctx.isAwaitingPrize()).isTrue();
        return match;
    }

    private RealCardMatch saved(RealCardMatch match) {
        Thread test = Thread.currentThread();
        match.ctx.setMatchType("PVP");
        match.ctx.setTurnStartedAt(Instant.now().minusSeconds(120));
        when(snapshotRepo.loadLatest(1L)).thenAnswer(call ->
            Thread.currentThread() == test ? Optional.of(match.ctx) : Optional.empty());
        return match;
    }

    private static InPlayPokemon bench(RealCardMatch match, Long player, String cardId) {
        InPlayPokemon pokemon = match.inPlay(cardId);
        match.ctx.getPlayerBoard(player).getBench().add(pokemon);
        return pokemon;
    }

    private void act(Long player, ActionType type) {
        engine.processAction(1L, player, new GameAction(type, player, null, null, null, null));
    }

    private void expire() {
        game.setTurnDeadlineAt(LocalDateTime.now().minusSeconds(1));
        engine.processTurnTimeouts();
    }

    private List<Game> expired(LocalDateTime deadline) {
        return deadline != null && !deadline.isAfter(LocalDateTime.now()) ? List.of(game) : List.of();
    }

    private void assertFreshClock() {
        assertThat(game.getTurnDeadlineAt()).isAfter(LocalDateTime.now().plusSeconds(80));
        assertThat(game.getNextTimeoutAt()).isAfter(LocalDateTime.now());
    }

    private void assertTurnPassed(RealCardMatch match) {
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);
        assertFreshClock();
    }

    private void assertCounters(int p1, int p2) {
        assertThat(game.getConsecutiveTimeoutsP1()).as("P1 timeouts").isEqualTo(p1);
        assertThat(game.getConsecutiveTimeoutsP2()).as("P2 timeouts").isEqualTo(p2);
    }
}
