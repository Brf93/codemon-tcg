package ar.edu.utn.frc.tup.piii.game.engine.service.strategy;

import java.util.List;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.model.AttackRequest;
import ar.edu.utn.frc.tup.piii.game.engine.service.DamageNarration;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;

import java.util.Map;

/**
 * "Put N damage counters on the defending Pokémon." Direct damage that bypasses
 * Weakness/Resistance and any damage modifiers. params: {counters, amount, direct}.
 */
public class DirectDamageCountersStrategy implements AttackEffectStrategy {
    private static final String DAMAGE_DEALT = "DAMAGE_DEALT";

    @Override public EffectType type() { return EffectType.DIRECT_DAMAGE_COUNTERS; }

    @Override
    public void apply(EffectContext ctx) {
        int amount = ctx.params().path("amount").asInt(0);
        if (amount <= 0) return;
        if (ctx.params().path("eachOpponent").asBoolean(false) && ctx.defenderBoard() != null) {
            List.copyOf(ctx.defenderBoard().getAllPokemonInPlay()).forEach(target -> put(ctx, target, amount));
        } else if (ctx.defender() != null) {
            put(ctx, ctx.defender(), amount);
        }
    }

    private void put(EffectContext ctx, InPlayPokemon defender, int amount) {
        defender.applyDamage(amount);
        AttackRequest req = ctx.request();
        req.markDamaged(defender);
        req.getResult().setDirect(true);
        if (ctx.game() != null && ctx.attacker() != null) {
            ctx.game().enqueueEvent(GameEvent.builder()
                .eventType(DAMAGE_DEALT)
                .gameId(ctx.game().getGameId())
                .payload(Map.of(
                    "attackerId", safeId(ctx.attacker().getInstanceId()),
                    "defenderId", safeId(defender.getInstanceId()),
                    "baseDamage", 0,
                    "bonusDamage", 0,
                    "weaknessApplied", false,
                    "resistanceApplied", false,
                    "finalDamage", amount,
                    "damageSteps", DamageNarration.direct("DIRECT_DAMAGE", amount,
                        req.getAttackerCardId(), req.getAttack() == null ? "" : req.getAttack().getName()),
                    "direct", true))
                .build());
        }
    }

    private String safeId(String value) { return value == null ? "" : value; }
}
