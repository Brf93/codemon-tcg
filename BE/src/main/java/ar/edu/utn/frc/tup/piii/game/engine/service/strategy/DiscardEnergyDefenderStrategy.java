package ar.edu.utn.frc.tup.piii.game.engine.service.strategy;

import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;

import java.util.List;
import java.util.Map;

public class DiscardEnergyDefenderStrategy implements AttackEffectStrategy {
    private static final String ENERGY_DISCARDED = "ENERGY_DISCARDED";

    @Override public EffectType type() { return EffectType.DISCARD_ENERGY_DEFENDER; }

    @Override
    public void apply(EffectContext ctx) {
        if (ctx.params().path("requireFlip").asBoolean(false)) {
            CoinResult r = ctx.attackCoin(type().name(), Map.of());
            if (r != CoinResult.HEADS) return;
        }
        InPlayPokemon defender = ctx.defender();
        PlayerBoard defBoard = ctx.defenderBoard();
        if (defender == null || defBoard == null) return;
        List<String> attached = defender.getAttachedEnergies();
        if (attached == null || attached.isEmpty()) return;

        boolean discardAll = ctx.params().path("count").isTextual()
            && "all".equalsIgnoreCase(ctx.params().path("count").asText());
        int toDiscard = discardAll ? attached.size() : ctx.params().path("count").asInt(1);
        if (!discardAll && toDiscard <= 0) return;

        List<String> discarded = EnergyDiscardSelector.discardMatching(
            attached,
            toDiscard,
            discardAll,
            ctx.params().path("energyType").asText("ANY"),
            ctx.game() == null ? null : ctx.game().getEnergyProfileLookup());
        if (discarded.isEmpty()) return;

        defBoard.getDiscardPile().addAll(discarded);
        if (ctx.game() != null) {
            ctx.game().enqueueEvent(GameEvent.builder()
                .eventType(ENERGY_DISCARDED)
                .gameId(ctx.game().getGameId())
                .payload(Map.of(
                    "playerId", defBoard.getUserId(),
                    "pokemonInstanceId", defender.getInstanceId(),
                    "cardIds", discarded))
                .build());
        }
    }
}
