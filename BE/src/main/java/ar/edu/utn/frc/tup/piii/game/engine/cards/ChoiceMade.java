package ar.edu.utn.frc.tup.piii.game.engine.cards;

import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingChoice;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingChoice.ChoiceOption;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.service.StatusEffectManager;

import java.util.List;

/** The answer to a {@link PendingChoice}, already checked against its options. */
public record ChoiceMade(PendingChoice choice, List<String> selected, GameContext ctx, StatusEffectManager statusEffects) {

    public List<ChoiceOption> options() {
        return selected.stream().map(choice::option).toList();
    }

    public ChoiceOption first() {
        return selected.isEmpty() ? null : choice.option(selected.get(0));
    }

    public PlayerBoard chooser() {
        return ctx.getPlayerBoard(choice.getPlayerId());
    }

    public PlayerBoard opponent() {
        return ctx.getOpponentBoard(choice.getPlayerId());
    }
}
