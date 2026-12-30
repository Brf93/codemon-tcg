package ar.edu.utn.frc.tup.piii.game.engine.service.strategy;

import ar.edu.utn.frc.tup.piii.game.engine.model.AttackRequest;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;

import java.util.Map;

public class FlipHeadsBonusDamageStrategy implements AttackEffectStrategy {
    @Override public EffectType type() { return EffectType.FLIP_HEADS_BONUS_DAMAGE; }

    @Override
    public void apply(EffectContext ctx) {
        int bonus = ctx.params().path("bonus").asInt(0);
        CoinResult result = ctx.attackCoin(type().name(), Map.of("bonus", bonus));
        if (result == CoinResult.HEADS) {
            AttackRequest req = ctx.request();
            req.setBonusDamage(req.getBonusDamage() + bonus);
            req.getExtra().put("narrationSourceKey", "COIN_HEADS_BONUS");
            req.getExtra().put("narrationCount", 1);
            req.getExtra().put("narrationUnitAmount", bonus);
        }
    }
}
