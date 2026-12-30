import { signal, WritableSignal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import en from '../../../../../public/i18n/en.json';
import es from '../../../../../public/i18n/es.json';
import { Card } from '../../../shared/models/card.models';
import { DeckDiscardBrowserConfig } from '../components/deck-discard-browser/deck-discard-browser.component';
import { buildChoiceWindow, choiceCardIds, choiceWindowSignal } from './pending-choice.utils';
import { ChoicePrompt, GameStateDTO, PendingChoiceDTO, PlayerBoardDTO } from './game.models';

const PROMPTS: Record<ChoicePrompt, true> = {
  BONUS_FOR_DAMAGE: true, BONUS_FOR_SLEEP: true, DISCARD_TOP_FOR_DAMAGE: true,
  DISCARD_ENERGY_FOR_DAMAGE: true, CONDITION: true, TAKE_SUPPORTERS: true, ORDER_TOP: true,
  DISCARD_TO_TOP: true, DISCARD_RIVAL_ENERGY: true, RIVAL_ENERGY_TO_MOVE: true,
  RIVAL_ENERGY_TARGET: true, SHUFFLE_RIVAL_DECK: true, DISCARD_FROM_HAND: true,
  ENERGY_TO_ATTACH: true, ENERGY_TARGET: true, TAKE_ENERGY_TYPES: true, ITEMS_FROM_DISCARD: true,
  THREE_COUNTERS_TARGET: true, EVOLUTION_FROM_DECK: true, FAIRY_ENERGY_TO_MOVE: true,
  NEW_ACTIVE: true,
};

const question = (over: Partial<PendingChoiceDTO> = {}): PendingChoiceDTO => ({
  playerId: 1, sourceCardId: 'xy1-19', sourceName: 'Lead', prompt: 'TAKE_SUPPORTERS',
  min: 0, max: 2, ordered: false, beforeAttack: false,
  options: [{ id: 'card:3', cardId: 'sup', pokemonInstanceId: null }],
  suggested: [], shownCardId: null, previous: null, ...over,
});

const card = (id: string, name: string, extra: Partial<Card> = {}) =>
  ({ id, name, imageSmallUrl: `${id}.png`, supertype: 'Trainer', ...extra }) as Card;

const CARDS = new Map([
  ['xy1-19', card('xy1-19', 'Gogoat', { attacks: [{ name: 'Lead' }, { name: 'Charge Dash' }] as Card['attacks'] })],
  ['xy1-103', card('xy1-103', 'Swellow', { abilities: [{ name: 'Drive Off' }] as Card['abilities'] })],
  ['sup', card('sup', 'Shauna')],
  ['pika', card('pika', 'Pikachu')],
  ['fire', card('fire', 'Fire Energy')],
]);

const pokemon = (instanceId: string, currentHp = 60) =>
  ({ instanceId, cardId: 'pika', name: 'Pikachu', currentHp, maxHp: 60 });

const BOARDS = [
  { active: pokemon('a'), bench: [pokemon('b'), pokemon('c')] },
  { active: null, bench: [] },
] as unknown as PlayerBoardDTO[];

describe('pending choice window', () => {
  let translate: TranslateService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideTranslateService()] });
    translate = TestBed.inject(TranslateService);
    translate.setTranslation('es', es);
    translate.setTranslation('en', en);
    translate.use('es');
  });

  const build = (over: Partial<PendingChoiceDTO> = {}) =>
    buildChoiceWindow(question(over), CARDS, BOARDS, translate);

  it('has a text for every prompt, option and source in both languages', () => {
    for (const lang of [es, en]) {
      const texts = lang.GAME.CHOICE as unknown as Record<string, unknown>;
      for (const prompt of Object.keys(PROMPTS)) {
        expect(texts[prompt]).withContext(prompt).toEqual(jasmine.stringMatching(/\S/));
      }
      expect(Object.keys(lang.GAME.CHOICE.OPTION)).toEqual(['YES', 'NO', 'ASLEEP', 'POISONED']);
    }
  });

  it('emits option ids, never card ids, and shows the real card', () => {
    const [preview] = build().cards;
    expect(preview).toEqual(jasmine.objectContaining({
      cardId: 'card:3', instanceKey: 'card:3', name: 'Shauna', imageUrl: 'sup.png', eligible: true,
    }));
  });

  it('names the attack in the player language', () => {
    expect(build().title).toBe('Dirigir');
    translate.use('en');
    expect(build().title).toBe('Lead');
  });

  it('names an Ability too, and falls back to the server name', () => {
    expect(build({ sourceCardId: 'xy1-103', sourceName: 'Drive Off' }).title)
      .toBe(es.CARD_TEXT.XY1_103.ABILITIES[0].NAME);
    expect(build({ sourceCardId: 'unknown' }).title).toBe('Lead');
  });

  it('can be skipped and closed only when the minimum is zero', () => {
    expect(build({ min: 0 })).toEqual(jasmine.objectContaining({ allowSkip: true, dismissible: true }));
    expect(build({ min: 1 })).toEqual(jasmine.objectContaining({
      allowSkip: false, dismissible: false, minSelectable: 1, maxSelectable: 2,
    }));
  });

  it('turns options without a card into buttons and shows the looked-at card', () => {
    const config = build({
      prompt: 'SHUFFLE_RIVAL_DECK', min: 1, max: 1, shownCardId: 'sup',
      options: ['YES', 'NO'].map((id) => ({ id, cardId: null, pokemonInstanceId: null })),
    });
    expect(config.choices).toEqual([{ id: 'YES', label: 'Sí' }, { id: 'NO', label: 'No' }]);
    expect(config.cards.map((c) => c.name)).toEqual(['Shauna']);
  });

  it('tells equal Pokémon apart, and which one holds an Energy', () => {
    const config = build({
      options: [
        { id: 'a', cardId: 'pika', pokemonInstanceId: 'a' },
        { id: 'b', cardId: 'pika', pokemonInstanceId: 'b' },
        { id: 'c', cardId: 'pika', pokemonInstanceId: 'c' },
        { id: 'c:0', cardId: 'fire', pokemonInstanceId: 'c' },
      ],
    });
    expect(config.cards.map((c) => `${c.name} | ${c.caption}`)).toEqual([
      'Pikachu | 60/60 PS · Activo',
      'Pikachu | 60/60 PS · Banca 1',
      'Pikachu | 60/60 PS · Banca 2',
      'Fire Energy | En Pikachu · Banca 2',
    ]);
  });

  it('asks for every card it draws once', () => {
    expect(choiceCardIds(question({ shownCardId: 'sup' }))).toEqual(['xy1-19', 'sup']);
  });

  describe('driven by the state', () => {
    let state: WritableSignal<GameStateDTO | null>;
    let blocked: WritableSignal<boolean>;
    let shown: () => DeckDiscardBrowserConfig | null;
    let load: jasmine.Spy;

    const sync = (pendingChoice: PendingChoiceDTO | null, extra: Partial<GameStateDTO> = {}) => {
      state.set({ finished: false, pendingChoice, ...extra } as GameStateDTO);
      TestBed.tick();
    };
    const block = (value: boolean) => {
      blocked.set(value);
      TestBed.tick();
    };

    beforeEach(() => {
      state = signal(null);
      blocked = signal(false);
      load = jasmine.createSpy('load').and.callFake((c: PendingChoiceDTO) =>
        of({ title: c.prompt } as DeckDiscardBrowserConfig));
      shown = TestBed.runInInjectionContext(() =>
        choiceWindowSignal({ state, userId: () => 1, blocked: () => blocked(), load }));
    });

    it('opens from a state alone, as after a reload', () => {
      sync(question());
      expect(shown()?.title).toBe('TAKE_SUPPORTERS');
    });

    it('stays closed for the other player and in a finished match', () => {
      sync(question({ playerId: 2 }));
      expect(shown()).toBeNull();
      sync(question(), { finished: true });
      expect(shown()).toBeNull();
    });

    it('keeps the same window when a new state repeats the question', () => {
      sync(question());
      const first = shown();
      sync(question(), { turnNumber: 4 });
      expect(shown()).toBe(first);
      expect(load).toHaveBeenCalledTimes(1);
    });

    it('does not reopen while the answer travels', () => {
      sync(question());
      block(true);
      expect(shown()).toBeNull();
      sync(question(), { turnNumber: 4 });
      expect(shown()).toBeNull();
      sync(null);
      block(false);
      expect(shown()).toBeNull();
    });

    it('asks the second step of a card', () => {
      sync(question({ prompt: 'ENERGY_TO_ATTACH' }));
      block(true);
      sync(question({ prompt: 'ENERGY_TARGET' }));
      block(false);
      expect(shown()?.title).toBe('ENERGY_TARGET');
    });

    it('asks again when the answer is rejected', () => {
      sync(question());
      block(true);
      block(false);
      expect(shown()?.title).toBe('TAKE_SUPPORTERS');
      expect(load).toHaveBeenCalledTimes(2);
    });

    it('waits until a reveal window is closed', () => {
      block(true);
      sync(question());
      expect(shown()).toBeNull();
      expect(load).not.toHaveBeenCalled();
      block(false);
      expect(shown()).not.toBeNull();
    });
  });
});
