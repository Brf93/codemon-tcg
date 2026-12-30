import { signal } from '@angular/core';
import en from '../../../../../public/i18n/en.json';
import es from '../../../../../public/i18n/es.json';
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
      evolutionBlocked: signal(false),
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
      cardService: { getCardById: (id: string) => of(
        id === 'xy1-19' ? { ...carta(id), attacks: [{ name: 'Lead' }] } as Card : carta(id)) },
      destroyRef: { onDestroy: () => () => {} },
      translate: { instant: (key: string, params?: { attack?: string }) =>
        key === 'CARD_TEXT.XY1_19.ATTACKS.0.NAME' ? 'Dirigir' : params?.attack ? `${params.attack}|${key}` : key },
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

describe('GameBoardComponent: título de las cartas reveladas', () => {
  it('usa el nombre del ataque en el idioma del jugador y no muestra la carta que ataca', () => {
    const t = Object.assign(Object.create(metodos), {
      myUserId: signal(1),
      cardService: { getCardById: (id: string) => of({ id, name: id, attacks: [{ name: 'Lead' }] } as Card) },
      destroyRef: { onDestroy: () => () => {} },
      translate: { instant: (key: string, params?: { attack: string }) =>
        key === 'CARD_TEXT.XY1_19.ATTACKS.0.NAME' ? 'Dirigir' : params ? params.attack : key },
      browserConfig: signal<DeckDiscardBrowserConfig | null>(null),
    });
    t.handleGameEvent({ eventType: 'CARDS_REVEALED', payload: {
      playerId: 2, sourceCardId: 'xy1-19', attackName: 'Lead', reason: 'TAKEN_FROM_DECK', cardIds: ['a'],
    } });
    expect(t.browserConfig().title).toBe('Dirigir');
    expect(t.browserConfig().cards.map((c: { name: string }) => c.name)).toEqual(['a']);
  });
});

describe('GameBoardComponent: tocar un destino avisa igual que arrastrar', () => {
  const carta = (name: string, supertype = 'Trainer') => ({ id: 'c', name, supertype }) as Card;
  const pokemon = (extra: Partial<InPlayPokemonDTO> = {}) =>
    ({ instanceId: 'a', name: 'Pikachu', damage: 0, types: [], attacks: [], ...extra }) as InPlayPokemonDTO;

  function tocar(card: Card, actionType: ActionType, donde: 'activo' | 'banca', objetivo = pokemon()) {
    const t = Object.assign(Object.create(metodos), {
      pendingTargetAction: signal<unknown>({ card, actionType }),
      gameState: signal({ energyAttachedThisTurn: true }),
      translate: { instant: (key: string) => key },
      onAction: jasmine.createSpy('onAction'),
      showActionFeedback: jasmine.createSpy('showActionFeedback'),
      triggerEnergyAttachFlightFromTap: () => {},
    });
    if (donde === 'activo') t.onActivePokemonSelected(objetivo);
    else t.onBenchSlotSelected({ pokemon: objetivo, index: 0 });
    expect(t.pendingTargetAction()).toBeNull();
    return t;
  }

  for (const donde of ['activo', 'banca'] as const) {
    it(`manda la segunda Energía para que el servidor diga por qué no (${donde})`, () => {
      const t = tocar(carta('Fire Energy', 'Energy'), ActionType.ATTACH_ENERGY, donde);
      expect(t.onAction).toHaveBeenCalledOnceWith(
        jasmine.objectContaining({ type: ActionType.ATTACH_ENERGY, targetPokemonId: 'a' }));
    });

    it(`hace lo mismo con una segunda Herramienta (${donde})`, () => {
      const t = tocar(carta('Muscle Band'), ActionType.PLAY_TOOL, donde, pokemon({ attachedTool: 'x' }));
      expect(t.onAction).toHaveBeenCalled();
    });

    it(`avisa que no hay daño para curar (${donde})`, () => {
      const t = tocar(carta('Potion'), ActionType.PLAY_ITEM, donde);
      expect(t.showActionFeedback).toHaveBeenCalledOnceWith('GAME.REJECTED.NOTHING_TO_HEAL');
      expect(t.onAction).not.toHaveBeenCalled();
    });
  }

  it('avisa que Switch no va sobre el Activo', () => {
    const t = tocar(carta('Switch'), ActionType.PLAY_ITEM, 'activo');
    expect(t.showActionFeedback).toHaveBeenCalledOnceWith('GAME.BOARD.CANNOT_PLAY_THERE');
    expect(t.onAction).not.toHaveBeenCalled();
  });

  it('avisa cuando la carta de la mano no tiene dónde jugarse', () => {
    const t = Object.assign(Object.create(metodos), {
      handPlayable: signal(true),
      resolveHandAction: () => null,
      translate: { instant: (key: string) => key },
      showActionFeedback: jasmine.createSpy('showActionFeedback'),
    });
    t.onHandCardClicked(carta('Raichu', 'Pokémon'));
    expect(t.showActionFeedback).toHaveBeenCalledOnceWith('GAME.BOARD.CANNOT_PLAY_THERE');
  });
});

describe('GameBoardComponent: moneda de Mental Trash', () => {
  const pedir = (metodo: string, ...args: unknown[]) => metodos[metodo].call(metodos, ...args);
  const reason = 'FLIP_TAILS_DISCARD_FROM_HAND';
  const payload = { tailsCount: 3, discardCount: 1, coins: 4 };

  it('habla de las cruces y de las cartas que se descartan', () => {
    expect(pedir('attackFlipHeaderKey', reason)).toBe('GAME.COIN_FLIP.HEADER.TAILS_DISCARD_HAND');
    expect(pedir('attackFlipSubtitleKey', reason, undefined, [], payload))
      .toBe('GAME.COIN_FLIP.SUB.TAILS_DISCARD_HAND');
    expect(pedir('attackFlipSubtitleKey', reason, undefined, [], { ...payload, discardCount: 0 }))
      .toBe('GAME.COIN_FLIP.SUB.TAILS_DISCARD_HAND_NONE');
    expect(pedir('attackFlipSubtitleParams', reason, undefined, [], payload) as unknown)
      .toEqual({ tails: 3, total: 4, count: 1 });
  });

  it('tiene los textos en los dos idiomas', () => {
    for (const lang of [es, en]) {
      const textos = lang.GAME.COIN_FLIP;
      expect(textos.HEADER.TAILS_DISCARD_HAND).toContain('{{attack}}');
      expect(textos.SUB.TAILS_DISCARD_HAND).toContain('{{tails}}');
      expect(textos.SUB.TAILS_DISCARD_HAND).toContain('{{count}}');
      expect(textos.SUB.TAILS_DISCARD_HAND_NONE).toContain('{{tails}}');
    }
  });
});
