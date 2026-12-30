package ar.edu.utn.frc.tup.piii.game.engine.state;

import ar.edu.utn.frc.tup.piii.game.engine.ActionType;
import ar.edu.utn.frc.tup.piii.game.engine.GameAction;
import ar.edu.utn.frc.tup.piii.game.engine.GameActionResult;
import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.cards.CardHandlerRegistry;
import ar.edu.utn.frc.tup.piii.game.engine.cards.ChoiceMade;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingChoice;
import ar.edu.utn.frc.tup.piii.game.engine.service.StatusEffectManager;

import java.util.List;
import java.util.Objects;

/** Checks the answer to a pending choice and hands it to the card that asked. */
final class ChoiceResolver {

    private ChoiceResolver() {
    }

    /** @return the answer, or null if it was rejected and the choice is still pending */
    static ChoiceMade resolve(GameContext ctx, GameAction action, CardHandlerRegistry registry,
                              StatusEffectManager statusEffects) {
        PendingChoice choice = ctx.getPendingChoice();
        if (action.type() != ActionType.SELECT_CHOICE || !Objects.equals(action.playerId(), choice.getPlayerId())) {
            ctx.setLastResult(GameActionResult.failure("Must choose what the card asks first"));
            return null;
        }
        List<String> selected = selectedOptionIds(action);
        if (!choice.accepts(selected)) {
            ctx.setLastResult(GameActionResult.failure("Invalid selection for " + choice.getSourceName()));
            return null;
        }
        ctx.setPendingChoice(null);
        ChoiceMade made = new ChoiceMade(choice, selected, ctx, statusEffects);
        if (!choice.isBeforeAttack()) {
            registry.handlersOf(choice.getSourceCardId()).forEach(handler -> handler.onChoiceMade(made));
        }
        return made;
    }

    private static List<String> selectedOptionIds(GameAction action) {
        Object raw = action.extra() == null ? null : action.extra().get("selectedOptionIds");
        return raw instanceof List<?> list ? list.stream().map(String::valueOf).toList() : null;
    }
}
