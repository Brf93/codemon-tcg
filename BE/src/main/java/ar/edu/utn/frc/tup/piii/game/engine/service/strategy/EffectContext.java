package ar.edu.utn.frc.tup.piii.game.engine.service.strategy;

import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.model.AttackRequest;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.port.RandomizerPort;
import ar.edu.utn.frc.tup.piii.game.engine.service.StatusEffectManager;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;

import java.util.HashMap;
import java.util.Map;

/**
 * Mutable per-effect context flowing between strategies of the same attack.
 *
 * Briefing § 2.2 "EffectContext": cuando un efecto depende del resultado de otro
 * (ej: flip de moneda que determina qué status aplicar). Strategies share state
 * through this object via the AttackRequest.extra map.
 *
 * Instances are created fresh per attack effect row — never reused across attacks.
 */
public final class EffectContext {

    private static final String ATTACK_COIN = "ATTACK_COIN";

    private final AttackRequest request;
    private final JsonNode params;
    private final StatusEffectManager statusManager;
    private final RandomizerPort randomizer;

    public EffectContext(AttackRequest request,
                         JsonNode params,
                         StatusEffectManager statusManager,
                         RandomizerPort randomizer) {
        this.request = request;
        this.params = params == null ? MissingNode.getInstance() : params;
        this.statusManager = statusManager;
        this.randomizer = randomizer;
    }

    public AttackRequest request() { return request; }
    public GameContext game() { return request.getContext(); }
    public InPlayPokemon attacker() { return request.getAttacker(); }
    public InPlayPokemon defender() { return request.getDefender(); }
    public Long attackerPlayerId() { return request.getAttackerPlayerId(); }
    public PlayerBoard attackerBoard() {
        return request.getContext() == null ? null
            : request.getContext().getPlayerBoard(request.getAttackerPlayerId());
    }
    public PlayerBoard defenderBoard() {
        if (request.getContext() == null) return null;
        return request.getContext().getOpponentBoard(request.getAttackerPlayerId());
    }
    public JsonNode params() { return params; }

    /**
     * The single "Flip a coin" of this attack. The first effect that needs it flips and
     * publishes the result; the remaining effects of the same attack reuse it, because the
     * card asks for one coin even when it decides several things (Clamp Crush, Dynamic Punch).
     */
    public CoinResult attackCoin(String reason, Map<String, Object> details) {
        if (request.getExtra().get(ATTACK_COIN) instanceof CoinResult alreadyFlipped) {
            return alreadyFlipped;
        }
        CoinResult result = randomizer.flipCoin();
        request.getExtra().put(ATTACK_COIN, result);
        if (game() != null) {
            Map<String, Object> payload = new HashMap<>(details);
            payload.put("context", "ATTACK_EFFECT");
            payload.put("reason", reason);
            payload.put("actorPlayerId", attackerPlayerId());
            payload.put("attackName", request.getAttack() == null ? null : request.getAttack().getName());
            payload.put("result", result.name());
            game().enqueueEvent(GameEvent.builder()
                .eventType("COIN_FLIP")
                .gameId(game().getGameId())
                .payload(payload)
                .build());
        }
        return result;
    }

    /**
     * True when the effect is unconditional, or when the attack's coin landed on the face
     * the card asks for (param {@code flip}: HEADS | TAILS).
     */
    public boolean coinAllows(EffectType type) {
        String face = params.path("flip").asText("");
        return face.isBlank() || attackCoin(type.name(), Map.of("effectFace", effectFace(face))).name().equals(face);
    }

    private String effectFace(String face) {
        return params.path("eitherFace").asBoolean(false) ? "ANY" : face;
    }

    public StatusEffectManager statusManager() { return statusManager; }
    public RandomizerPort randomizer() { return randomizer; }
}
