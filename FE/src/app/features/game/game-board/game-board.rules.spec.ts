import { signal } from '@angular/core';
import { of } from 'rxjs';
import { Card } from '../../../shared/models/card.models';
import { DeckDiscardBrowserConfig } from '../components/deck-discard-browser/deck-discard-browser.component';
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

describe('GameBoardComponent: elecciones y cartas reveladas', () => {
  const carta = (id: string) => ({ id, name: id, imageSmallUrl: '', supertype: 'Trainer' }) as Card;

  function tablero() {
    return Object.assign(Object.create(metodos), {
      myUserId: signal(1),
      cardService: { getCardById: (id: string) => of(carta(id)) },
      destroyRef: { onDestroy: () => () => {} },
      translate: { instant: (key: string) => key },
      browserConfig: signal<DeckDiscardBrowserConfig | null>(null),
      onAction: jasmine.createSpy('onAction'),
    });
  }

  const revelar = (playerId: number, reason: string, cardIds: string[]) => {
    const t = tablero();
    t.handleGameEvent({ eventType: 'CARDS_REVEALED', payload: { playerId, reason, cardIds, attackName: 'Lead' } });
    return t.browserConfig() as DeckDiscardBrowserConfig | null;
  };

  it('responde con los ids de las opciones', () => {
    const t = tablero();
    t.onChoiceAnswered(['card:2', 'card:0']);
    expect(t.onAction).toHaveBeenCalledOnceWith({
      type: ActionType.SELECT_CHOICE, extra: { selectedOptionIds: ['card:2', 'card:0'] },
    });
  });

  it('muestra al otro jugador las cartas tomadas del mazo, sin nada para elegir', () => {
    const ventana = revelar(2, 'TAKEN_FROM_DECK', ['a', 'a'])!;
    expect(ventana.maxSelectable).toBe(0);
    expect(ventana.cards.map((c) => c.instanceKey)).toEqual(['a:reveal:0', 'a:reveal:1']);
    expect(ventana.subtitle).toBe('GAME.MODAL.DECK_SEARCH_REVEAL_SUBTITLE_MANY');
  });

  it('dice que la carta mostrada volvió al mazo', () => {
    expect(revelar(2, 'SHUFFLED_FROM_HAND', ['a'])!.subtitle).toBe('GAME.MODAL.SHUFFLED_REVEAL_SUBTITLE');
  });

  it('no le muestra la ventana al dueño de las cartas', () => {
    expect(revelar(1, 'TAKEN_FROM_DECK', ['a'])).toBeNull();
  });

  it('bloquea todo mientras viaja la respuesta', () => {
    expect(tablero().scopeForAction(ActionType.SELECT_CHOICE)).toBe('global');
  });
});
