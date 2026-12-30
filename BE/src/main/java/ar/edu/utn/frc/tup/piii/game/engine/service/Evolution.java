package ar.edu.utn.frc.tup.piii.game.engine.service;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.ActivePokemonEventFactory;
import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.model.CardMapper;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;

import java.util.ArrayList;
import java.util.Map;

/** Puts an evolution card onto a Pokémon in play. Shared by the hand, Evosoda and the Abilities that evolve. */
public final class Evolution {

    public static final String FIRST_TURN = "You cannot evolve on your first turn";

    private Evolution() {
    }

    /**
     * Neither player can evolve, or play Evosoda, on their own first turn. Turns are counted for the whole
     * match: 1 is the first turn of one player and 2 of the other, and sudden death starts them again.
     */
    public static boolean isFirstTurnOfAPlayer(int turnNumber) {
        return turnNumber <= 2;
    }

    /** Puts the evolution card onto the Pokemon, which keeps its damage, Energy and Tool. */
    public static InPlayPokemon evolve(GameContext ctx, PlayerBoard pb, InPlayPokemon target, Card evolutionCard) {
        boolean activeEvolution = pb.getActive() != null
            && pb.getActive().getInstanceId().equals(target.getInstanceId());
        InPlayPokemon evolved = new CardMapper().toInPlay(evolutionCard);
        evolved.setInstanceId(target.getInstanceId());
        evolved.setTurnsInPlay(target.getTurnsInPlay());
        evolved.setAttachedEnergies(new ArrayList<>(target.getAttachedEnergies()));
        evolved.setAttachedTool(target.getAttachedTool());
        evolved.setDamage(target.getDamage());
        evolved.setCurrentHp(Math.max(0, evolved.getMaxHp() - target.getDamage()));
        evolved.setEvolvedThisTurn(true);
        replaceInPlay(pb, target, evolved);

        pb.getDiscardPile().add(target.getCardId());

        ctx.enqueueEvent(GameEvent.builder()
            .eventType("POKEMON_EVOLVED")
            .gameId(ctx.getGameId())
            .payload(Map.of("playerId", pb.getUserId(), "fromCardId", target.getCardId(),
                "toCardId", evolutionCard.getId(), "pokemonName", evolved.getName()))
            .build());

        // The evolution is the one that lost them, so it is the one the messages name.
        evolved.getStatusConditions().addAll(target.getStatusConditions());
        StatusEffectManager.publishAllRemoved(ctx, pb.getUserId(), evolved, "EVOLUTION");
        evolved.getStatusConditions().clear();

        if (activeEvolution) {
            ctx.enqueueEvent(ActivePokemonEventFactory.entered(
                ctx.getGameId(), pb.getUserId(), evolved, ActivePokemonEventFactory.SOURCE_EVOLUTION_ACTIVE));
        }
        return evolved;
    }

    private static void replaceInPlay(PlayerBoard pb, InPlayPokemon old, InPlayPokemon evolved) {
        if (pb.getActive() != null && pb.getActive().getInstanceId().equals(old.getInstanceId())) {
            pb.setActive(evolved);
        } else {
            int idx = -1;
            for (int i = 0; i < pb.getBench().size(); i++) {
                if (pb.getBench().get(i).getInstanceId().equals(old.getInstanceId())) {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0) {
                pb.getBench().set(idx, evolved);
            }
        }
    }
}
