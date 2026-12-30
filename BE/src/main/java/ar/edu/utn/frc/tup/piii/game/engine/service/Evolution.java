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

    private Evolution() {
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
        evolved.getStatusConditions().clear();

        boolean statusRemoved = !target.getStatusConditions().isEmpty();

        replaceInPlay(pb, target, evolved);

        pb.getDiscardPile().add(target.getCardId());

        ctx.enqueueEvent(GameEvent.builder()
            .eventType("POKEMON_EVOLVED")
            .gameId(ctx.getGameId())
            .payload(Map.of("playerId", pb.getUserId(), "fromCardId", target.getCardId(),
                "toCardId", evolutionCard.getId(), "pokemonName", evolved.getName()))
            .build());

        if (statusRemoved) {
            ctx.enqueueEvent(GameEvent.builder()
                .eventType("STATUS_REMOVED")
                .gameId(ctx.getGameId())
                .payload(Map.of("playerId", pb.getUserId(), "pokemonName", evolved.getName(),
                    "reason", "EVOLUTION"))
                .build());
        }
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
