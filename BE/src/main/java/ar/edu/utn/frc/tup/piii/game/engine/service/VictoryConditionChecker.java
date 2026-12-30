package ar.edu.utn.frc.tup.piii.game.engine.service;

import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.model.CardMapper;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.Marker;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.state.SetupState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class VictoryConditionChecker {

    private static final String GAME_OVER = "GAME_OVER";
    private static final String SUDDEN_DEATH_START = "SUDDEN_DEATH_START";
    private static final String PRIZES = "PRIZES";
    private static final String DECK_EMPTY = "DECK_EMPTY";
    private static final String NO_POKEMON = "NO_POKEMON";

    public void checkPrizesWon(GameContext context, Long prizeTakerId) {
        if (context.isFinished()) {
            return;
        }

        PlayerBoard prizeTakerBoard = context.getPlayerBoard(prizeTakerId);
        if (prizeTakerBoard.getPrizesCount() == 0) {
            declareWinner(context, prizeTakerId, PRIZES);
        }
    }

    public void checkDeckEmpty(GameContext context) {
        if (context.isFinished()) {
            return;
        }

        Long currentPlayerId = context.getCurrentTurnPlayerId();
        if (currentPlayerId == null) {
            return;
        }

        PlayerBoard currentPlayerBoard = context.getPlayerBoard(currentPlayerId);
        if (currentPlayerBoard.getDeck().isEmpty()) {
            declareLoser(context, currentPlayerId, DECK_EMPTY);
        }
    }

    public void checkNoPokemon(GameContext context, Long playerId) {
        if (context.isFinished()) {
            return;
        }

        if (hasNoPokemonInPlay(context.getPlayerBoard(playerId))) {
            declareLoser(context, playerId, NO_POKEMON);
        }
    }

    /**
     * Running out of cards is not checked here: a player only loses for it when their turn
     * starts and they cannot draw (see {@link #checkDeckEmpty}).
     */
    public void checkAllConditions(GameContext context) {
        if (context.isFinished() || context.inSetup()) {
            return;
        }

        List<String> player1Losses = collectLosingReasons(context, context.getPlayer1Id());
        List<String> player2Losses = collectLosingReasons(context, context.getPlayer2Id());

        boolean player1Loses = !player1Losses.isEmpty();
        boolean player2Loses = !player2Losses.isEmpty();

        if (player1Loses && player2Loses) {
            if (player1Losses.size() == player2Losses.size()) {
                initiateSuddenDeath(context);
                return;
            }
            if (player1Losses.size() > player2Losses.size()) {
                declareWinner(context, context.getPlayer2Id(), player1Losses.get(0));
                return;
            }
            declareWinner(context, context.getPlayer1Id(), player2Losses.get(0));
            return;
        }

        if (player1Loses) {
            declareWinner(context, context.getPlayer2Id(), player1Losses.get(0));
            return;
        }

        if (player2Loses) {
            declareWinner(context, context.getPlayer1Id(), player2Losses.get(0));
        }
    }

    public void declareWinner(GameContext context, Long winnerId, String reason) {
        Long loserId = context.getOpponentId(winnerId);
        context.setFinished(true);
        context.setWinnerId(winnerId);
        context.setLoserId(loserId);
        context.setEndReason(reason);
        context.enqueueEvent(GameEvent.builder()
            .eventType(GAME_OVER)
            .gameId(context.getGameId())
            .payload(Map.of(
                "winnerId", winnerId,
                "loserId", loserId,
                "reason", reason
            ))
            .build());
    }

    public void initiateSuddenDeath(GameContext context) {
        context.setSuddenDeath(true);
        context.setFinished(false);
        context.setWinnerId(null);
        context.setLoserId(null);
        context.setEndReason(null);
        context.setCurrentTurnPlayerId(null);
        context.setTurnNumber(0);
        context.clearPendingPrizes();
        context.clearPendingReplacements();
        context.getParalyzedOnTurn().clear();
        context.getSetupConfirmedPlayerIds().clear();
        returnAllCardsToDecks(context);

        context.enqueueEvent(GameEvent.builder()
            .eventType(SUDDEN_DEATH_START)
            .gameId(context.getGameId())
            .payload(Map.of())
            .build());

        context.transitionTo(new SetupState(
            Objects.requireNonNull(context.getRandomizer(), "GameContext.randomizer must be set"),
            new CardMapper()
        ));
    }

    /** Sudden death is a new game: every card goes back to its owner's deck before dealing again. */
    private void returnAllCardsToDecks(GameContext context) {
        String stadium = context.getBoard().getActiveStadiumCardId();
        Long stadiumOwnerId = context.getBoard().getActiveStadiumOwnerId();
        if (stadium != null && stadiumOwnerId != null) {
            context.getPlayerBoard(stadiumOwnerId).getDiscardPile().add(stadium);
        }
        context.getBoard().setActiveStadiumCardId(null);
        context.getBoard().setActiveStadiumOwnerId(null);

        for (Long playerId : List.of(context.getPlayer1Id(), context.getPlayer2Id())) {
            PlayerBoard board = context.getPlayerBoard(playerId);
            List<String> cards = new ArrayList<>(board.getDeck());
            cards.addAll(board.getHand());
            cards.addAll(board.getDiscardPile());
            cards.addAll(board.getPrizes());
            for (InPlayPokemon pokemon : board.getAllPokemonInPlay()) {
                cards.add(pokemon.getCardId());
                cards.addAll(pokemon.getAttachedEnergies());
                if (pokemon.getAttachedTool() != null) {
                    cards.add(pokemon.getAttachedTool());
                }
            }
            board.setDeck(cards);
            board.setHand(new ArrayList<>());
            board.setDiscardPile(new ArrayList<>());
            board.setPrizes(new ArrayList<>());
            board.setActive(null);
            board.setBench(new ArrayList<>());
            board.setMarker(new Marker());
        }
    }

    private void declareLoser(GameContext context, Long loserId, String reason) {
        declareWinner(context, context.getOpponentId(loserId), reason);
    }

    private List<String> collectLosingReasons(GameContext context, Long playerId) {
        List<String> reasons = new ArrayList<>();
        if (playerId == null) {
            return reasons;
        }

        PlayerBoard playerBoard = context.getPlayerBoard(playerId);
        PlayerBoard opponentBoard = context.getOpponentBoard(playerId);

        if (opponentBoard.getPrizesCount() == 0) {
            reasons.add(PRIZES);
        }
        if (hasNoPokemonInPlay(playerBoard)) {
            reasons.add(NO_POKEMON);
        }
        return reasons;
    }

    private boolean hasNoPokemonInPlay(PlayerBoard board) {
        return board.getActive() == null && board.getBench().isEmpty();
    }

}
