package ar.edu.utn.frc.tup.piii.game.engine.service.strategy;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.SecureShuffle;

import java.util.Map;
import java.util.Optional;

/**
 * "Search your deck for a [type] Energy card and attach it to this Pokémon. Shuffle your deck
 * afterward." Every copy is the same card, so there is nothing to choose.
 * params: { energyType, thenSwitch } — thenSwitch: "If you attached Energy in this way, switch
 * this Pokémon with 1 of your Benched Pokémon" (Energy Glide).
 */
public class AttachDeckEnergyStrategy implements AttackEffectStrategy {

    @Override public EffectType type() { return EffectType.ATTACH_DECK_ENERGY; }

    @Override
    public void apply(EffectContext ctx) {
        PlayerBoard board = ctx.attackerBoard();
        if (board == null || ctx.attacker() == null) return;
        String type = ctx.params().path("energyType").asText("");
        Optional<String> energy = board.getDeck().stream().filter(id -> isBasicEnergy(ctx, id, type)).findFirst();
        energy.ifPresent(cardId -> {
            board.getDeck().remove(cardId);
            ctx.attacker().getAttachedEnergies().add(cardId);
            ctx.game().enqueueEvent(GameEvent.builder()
                .eventType("ENERGY_ATTACHED")
                .gameId(ctx.game().getGameId())
                .payload(Map.of("playerId", ctx.attackerPlayerId(), "cardId", cardId,
                    "targetInstanceId", ctx.attacker().getInstanceId()))
                .build());
        });
        SecureShuffle.shuffle(board.getDeck());
        if (energy.isPresent() && ctx.params().path("thenSwitch").asBoolean(false)) {
            new SwitchSelfWithBenchStrategy().apply(ctx);
        }
    }

    private boolean isBasicEnergy(EffectContext ctx, String cardId, String type) {
        Card card = ctx.game().getCardLookup().get(cardId);
        return card != null && "Energy".equals(card.getSupertype()) && (type + " Energy").equals(card.getName());
    }
}
