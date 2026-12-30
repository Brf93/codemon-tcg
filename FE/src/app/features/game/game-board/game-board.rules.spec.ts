import { signal } from '@angular/core';
import { Card } from '../../../shared/models/card.models';
import { ActionType, InPlayPokemonDTO } from './game.models';
import { GameBoardComponent } from './game-board.component';

type Metodos = Record<string, (...args: unknown[]) => unknown>;
const metodos = GameBoardComponent.prototype as unknown as Metodos;

describe('GameBoardComponent: texto de la moneda', () => {
  const texto = (result: string, effectFace?: string) =>
    metodos['attackFlipSubtitleKey'].call(
      metodos, 'APPLY_PARALYZED', result, undefined, effectFace ? { effectFace } : {});
  const clave = (k: string) => `GAME.COIN_FLIP.SUB.${k}`;

  it('sin dato, el efecto sale con cara', () => {
    expect(texto('HEADS')).toBe(clave('GENERIC_HEADS'));
    expect(texto('TAILS')).toBe(clave('GENERIC_TAILS'));
  });

  it('dice que el efecto se aplica con cruz cuando la carta lo pide así', () => {
    expect(texto('HEADS', 'TAILS')).toBe(clave('GENERIC_HEADS_NONE'));
    expect(texto('TAILS', 'TAILS')).toBe(clave('GENERIC_TAILS_APPLIES'));
  });

  it('dice que el efecto se aplica con las dos caras cuando cada una hace algo', () => {
    expect(texto('HEADS', 'ANY')).toBe(clave('GENERIC_HEADS'));
    expect(texto('TAILS', 'ANY')).toBe(clave('GENERIC_TAILS_APPLIES'));
  });
});

describe('GameBoardComponent: Evosoda', () => {
  const evosoda = { id: 'evo', name: 'Evosoda' } as Card;
  const raichu = { id: 'raichu', name: 'Raichu', evolvesFrom: 'Pikachu', subtypes: ['Stage 1'] } as Card;

  const pikachu = (instanceId: string, turnsInPlay = 1) =>
    ({ instanceId, name: 'Pikachu', turnsInPlay, evolvedThisTurn: false }) as InPlayPokemonDTO;

  function elegir(active: InPlayPokemonDTO, bench: InPlayPokemonDTO[]) {
    const tablero = Object.assign(Object.create(metodos), {
      myBoard: signal({ active, bench }),
      browserCards: new Map([[raichu.id, raichu]]),
      deckSearchPrompt: signal(null),
      pendingBrowserAction: signal({ card: evosoda }),
      browserConfig: signal({}),
      pendingTargetAction: signal(null),
      onAction: jasmine.createSpy('onAction'),
    });
    tablero.onBrowserConfirmed([raichu.id]);
    return tablero;
  }

  it('evoluciona directo cuando hay un solo Pokémon posible', () => {
    const tablero = elegir(pikachu('a'), [pikachu('recién bajado', 0)]);
    expect(tablero.onAction).toHaveBeenCalledOnceWith(jasmine.objectContaining({
      type: ActionType.PLAY_ITEM, cardId: 'evo', extra: { selectedCardIds: ['raichu'] },
    }));
    expect(tablero.pendingTargetAction()).toBeNull();
  });

  it('pregunta cuál evoluciona cuando hay más de uno, y solo acepta esos', () => {
    const listo = pikachu('b');
    const nuevo = pikachu('c', 0);
    const tablero = elegir(pikachu('a'), [listo, nuevo]);
    expect(tablero.onAction).not.toHaveBeenCalled();

    const pendiente = tablero.pendingTargetAction();
    expect(pendiente.evolution).toBe(raichu);
    expect(tablero.isEligibleTarget(pendiente, listo, false)).toBeTrue();
    expect(tablero.isEligibleTarget(pendiente, nuevo, false)).toBeFalse();
  });
});
