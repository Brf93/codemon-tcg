package ar.edu.utn.frc.tup.piii.game.engine.service;

import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.energy.EnergyProfile;

import java.util.Map;

/** Which type of Energy an attached card provides. Rainbow Energy provides every type while in play. */
public final class AttachedEnergies {

    private AttachedEnergies() {
    }

    public static int count(InPlayPokemon pokemon, String type, GameContext ctx) {
        if (pokemon == null || pokemon.getAttachedEnergies() == null) {
            return 0;
        }
        return (int) pokemon.getAttachedEnergies().stream().filter(id -> provides(id, type, ctx)).count();
    }

    public static boolean has(InPlayPokemon pokemon, String type, GameContext ctx) {
        return count(pokemon, type, ctx) > 0;
    }

    public static boolean provides(String cardId, String type, GameContext ctx) {
        Map<String, EnergyProfile> profiles = ctx == null ? null : ctx.getEnergyProfileLookup();
        EnergyProfile profile = profiles == null || cardId == null ? null : profiles.get(cardId);
        return profile != null && (profile.providesAny()
            || profile.provides() != null && profile.provides().stream().anyMatch(type::equalsIgnoreCase));
    }
}
