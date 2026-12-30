package ar.edu.utn.frc.tup.piii.game.engine.service;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;

/**
 * Evosoda: "Search your deck for a card that evolves from 1 of your Pokemon and put it onto that
 * Pokemon. You can't use this card during your first turn or on a Pokemon that was put into play
 * this turn." Shared by the engine, the bot and the list of unplayable cards.
 */
public final class EvosodaRules {

    private EvosodaRules() {}

    public static boolean canEvolve(InPlayPokemon pokemon, Card evolution) {
        return evolution.getEvolvesFrom() != null
            && evolution.getEvolvesFrom().equalsIgnoreCase(pokemon.getName())
            && pokemon.getTurnsInPlay() >= 1
            && !pokemon.isEvolvedThisTurn();
    }
}
