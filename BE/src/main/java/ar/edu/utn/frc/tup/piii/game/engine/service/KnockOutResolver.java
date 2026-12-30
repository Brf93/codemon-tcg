package ar.edu.utn.frc.tup.piii.game.engine.service;

import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.cards.CardHandlerRegistry;
import ar.edu.utn.frc.tup.piii.game.engine.cards.context.KnockOutContext;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class KnockOutResolver {

    private static final String POKEMON_KO = "POKEMON_KO";
    private static final String PRIZE_AVAILABLE = "PRIZE_AVAILABLE";
    private static final String PRIZE_TAKEN = "PRIZE_TAKEN";
    private static final String ACTIVE_REPLACEMENT_REQUIRED = "ACTIVE_REPLACEMENT_REQUIRED";

    private final VictoryConditionChecker victoryConditionChecker;
    private final CardHandlerRegistry registry;

    public KnockOutResolver(VictoryConditionChecker victoryConditionChecker, CardHandlerRegistry registry) {
        this.victoryConditionChecker = Objects.requireNonNull(victoryConditionChecker);
        this.registry = Objects.requireNonNull(registry);
    }

    /**
     * Used by between-turns damage (poison/burn): takes prizes immediately without pausing for player input.
     */
    public boolean resolveIfKnockedOutImmediate(GameContext context, InPlayPokemon target, InPlayPokemon attacker) {
        return resolveAll(context, Collections.singletonList(target), attacker, true);
    }

    public boolean resolveIfKnockedOut(GameContext context, InPlayPokemon target, InPlayPokemon attacker) {
        return resolveAll(context, Collections.singletonList(target), attacker, false);
    }

    /**
     * Resolves together every Pokemon knocked out by the same attack or between-turns step.
     * All of them leave play before anybody wins or loses, so a double knock out can end in
     * sudden death instead of favouring whoever was checked first.
     *
     * @param autoTakePrize take the prizes now instead of waiting for the player to pick them
     * @return true if at least one Pokemon was knocked out
     */
    public boolean resolveAll(GameContext context, List<InPlayPokemon> targets, InPlayPokemon attacker,
                              boolean autoTakePrize) {
        if (context == null || context.getBoard() == null) {
            return false;
        }
        // The attacker goes last: its opponent's abilities may knock it out in return (Destiny Burst).
        List<InPlayPokemon> candidates = new ArrayList<>(targets);
        candidates.add(attacker);

        List<KnockOut> knockOuts = new ArrayList<>();
        for (InPlayPokemon candidate : candidates) {
            KnockOut knockOut = leavePlay(context, candidate, attacker);
            if (knockOut != null) {
                knockOuts.add(knockOut);
            }
        }
        if (knockOuts.isEmpty()) {
            return false;
        }

        boolean someoneOutOfPokemon = knockOuts.stream().anyMatch(ko -> ko.owner().getAllPokemonInPlay().isEmpty());
        if (!autoTakePrize && !someoneOutOfPokemon) {
            for (KnockOut ko : knockOuts) {
                schedulePrizeTaking(context, ko.prizeTaker(), ko.prizes());
                if (ko.wasActive()) {
                    deferReplacementUntilAfterPrize(context, ko.owner().getUserId());
                }
            }
            return true;
        }

        for (KnockOut ko : knockOuts) {
            int taken = takePrizesNow(ko.prizeTaker(), ko.prizes());
            if (taken > 0) {
                publishPrizeTaken(context, ko.prizeTaker().getUserId(), taken, ko.prizeTaker().getPrizesCount());
            }
        }
        victoryConditionChecker.checkAllConditions(context);
        if (context.isFinished() || context.inSetup()) {
            return true;
        }
        for (KnockOut ko : knockOuts) {
            if (ko.wasActive()) {
                requestReplacement(context, ko.owner().getUserId());
            }
        }
        return true;
    }

    private record KnockOut(PlayerBoard owner, PlayerBoard prizeTaker, boolean wasActive, int prizes) {}

    /** Takes a Pokemon with no HP left out of play. Returns null if it is not knocked out or already left. */
    private KnockOut leavePlay(GameContext context, InPlayPokemon target, InPlayPokemon attacker) {
        if (target == null || target.getCurrentHp() > 0) {
            return null;
        }
        PlayerBoard ownerBoard = findOwnerBoard(context, target);
        if (ownerBoard == null) {
            return null;
        }
        PlayerBoard prizeTakerBoard = context.getOpponentBoard(ownerBoard.getUserId());
        boolean wasActive = ownerBoard.getActive() != null
            && Objects.equals(ownerBoard.getActive().getInstanceId(), target.getInstanceId());
        int prizesToTake = target.isEx() || target.isMega() ? 2 : 1;
        int koExperience = target.isMega() ? 5 : 2;
        context.getKoExperienceByPlayerId().merge(prizeTakerBoard.getUserId(), koExperience, (a, b) -> a + b);

        // Before leaving play: "if this Pokemon is your Active Pokemon and is Knocked Out" abilities look at the board.
        registry.getHandler(target.getCardId()).onKnockedOut(new KnockOutContext(target, attacker, context), context);
        removeFromPlay(ownerBoard, target);
        discardKnockedOutPokemon(ownerBoard, target);

        publishPokemonKnockedOut(context, ownerBoard.getUserId(), target, prizesToTake);
        return new KnockOut(ownerBoard, prizeTakerBoard, wasActive, prizesToTake);
    }

    private PlayerBoard findOwnerBoard(GameContext context, InPlayPokemon target) {
        for (PlayerBoard board : List.of(context.getBoard().getPlayer1Board(), context.getBoard().getPlayer2Board())) {
            if (board == null) {
                continue;
            }
            if (board.getActive() != null
                && Objects.equals(board.getActive().getInstanceId(), target.getInstanceId())) {
                return board;
            }
            boolean inBench = board.getBench().stream()
                .anyMatch(pokemon -> Objects.equals(pokemon.getInstanceId(), target.getInstanceId()));
            if (inBench) {
                return board;
            }
        }
        return null;
    }

    private void removeFromPlay(PlayerBoard ownerBoard, InPlayPokemon target) {
        if (ownerBoard.getActive() != null
            && Objects.equals(ownerBoard.getActive().getInstanceId(), target.getInstanceId())) {
            ownerBoard.setActive(null);
            return;
        }
        ownerBoard.getBench().removeIf(pokemon -> Objects.equals(pokemon.getInstanceId(), target.getInstanceId()));
    }

    private void discardKnockedOutPokemon(PlayerBoard ownerBoard, InPlayPokemon knockedOut) {
        ownerBoard.getDiscardPile().addAll(knockedOut.getAttachedEnergies());
        if (knockedOut.getAttachedTool() != null) {
            ownerBoard.getDiscardPile().add(knockedOut.getAttachedTool());
        }
        if (knockedOut.getCardId() != null) {
            ownerBoard.getDiscardPile().add(knockedOut.getCardId());
        }
    }

    private int takePrizesNow(PlayerBoard prizeTakerBoard, int prizesToTake) {
        int taken = 0;
        while (taken < prizesToTake && prizeTakerBoard.getPrizesCount() > 0) {
            if (!prizeTakerBoard.getPrizes().isEmpty()) {
                prizeTakerBoard.getHand().add(prizeTakerBoard.getPrizes().remove(0));
            }
            prizeTakerBoard.setPrizesCount(prizeTakerBoard.getPrizesCount() - 1);
            taken++;
        }
        return taken;
    }

    private void publishPrizeTaken(GameContext context, Long playerId, int count, int prizesRemaining) {
        context.enqueueEvent(GameEvent.builder()
            .eventType(PRIZE_TAKEN)
            .gameId(context.getGameId())
            .payload(Map.of(
                "playerId", playerId,
                "count", count,
                "prizesRemaining", prizesRemaining
            ))
            .build());
    }

    private void schedulePrizeTaking(GameContext context, PlayerBoard prizeTakerBoard, int prizesToTake) {
        int available = Math.min(prizesToTake, prizeTakerBoard.getPrizesCount());
        if (available <= 0) {
            return;
        }
        context.queuePrizeTaking(prizeTakerBoard.getUserId(), available);
        context.enqueueEvent(GameEvent.builder()
            .eventType(PRIZE_AVAILABLE)
            .gameId(context.getGameId())
            .payload(Map.of(
                "playerId", prizeTakerBoard.getUserId(),
                "count", available
            ))
            .build());
    }

    private void publishPokemonKnockedOut(
        GameContext context,
        Long ownerId,
        InPlayPokemon knockedOut,
        int prizesToTake
    ) {
        context.enqueueEvent(GameEvent.builder()
            .eventType(POKEMON_KO)
            .gameId(context.getGameId())
            .payload(Map.of(
                "pokemonId", safeValue(knockedOut.getCardId()),
                "targetInstanceId", knockedOut.getInstanceId(),
                "ownerId", ownerId,
                "prizesToTake", prizesToTake
            ))
            .build());
    }

    private void requestReplacement(GameContext context, Long playerId) {
        if (context.isAwaitingReplacement()) {
            context.queuePendingReplacement(playerId);
            return;
        }
        context.setAwaitingReplacement(true);
        context.setAwaitingReplacementPlayerId(playerId);
        publishReplacementRequired(context, playerId);
    }

    private void deferReplacementUntilAfterPrize(GameContext context, Long playerId) {
        context.queuePendingReplacement(playerId);
    }

    private void publishReplacementRequired(GameContext context, Long playerId) {
        context.enqueueEvent(GameEvent.builder()
            .eventType(ACTIVE_REPLACEMENT_REQUIRED)
            .gameId(context.getGameId())
            .payload(Map.of("playerId", playerId))
            .build());
    }

    private String safeValue(String value) {
        return value == null ? "" : value;
    }
}
