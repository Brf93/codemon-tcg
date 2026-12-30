import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import en from '../../../../../../public/i18n/en.json';
import es from '../../../../../../public/i18n/es.json';
import { GameEvent } from '../../game-board/game.models';
import { EventSequencerService } from '../../services/event-sequencer.service';
import { BattleLogToggleComponent, SILENT_EVENTS } from './battle-log-toggle.component';

/** Every `eventType` the server sends (BE/src/main). A new one has to be added here. */
const SERVER_EVENTS = [
  'ABILITY_USED', 'ACTION_REJECTED', 'ACTIVE_POKEMON_ENTERED', 'ACTIVE_REPLACED', 'ACTIVE_REPLACEMENT_REQUIRED',
  'ATTACH_ENERGY_TARGETS_REQUESTED', 'ATTACH_FROM_DISCARD_NOOP', 'ATTACH_FROM_DISCARD_RESOLVED', 'ATTACK_DECLARED',
  'BENCH_TARGETS_REQUESTED', 'BETWEEN_TURNS_DAMAGE', 'CARDS_DRAWN', 'CARDS_REVEALED', 'CARD_DRAWN', 'CARD_SEARCHED',
  'COIN_FLIP', 'DAMAGE_DEALT', 'DECK_SEARCH_NOOP', 'DECK_SEARCH_REQUESTED', 'DECK_SEARCH_RESOLVED',
  'ENERGY_ATTACHED', 'ENERGY_DISCARDED', 'ENERGY_MOVED', 'ENERGY_MOVE_REQUESTED', 'ENERGY_MOVE_SKIPPED',
  'GAME_OVER', 'GAME_START', 'GEOMANCY_SKIPPED', 'INITIAL_HAND_DEALT', 'MATCH_RESULT', 'MULLIGAN',
  'MULLIGAN_REVEAL', 'PLAYER_DISCONNECTED', 'PLAYER_RECONNECTED', 'POKEMON_EVOLVED', 'POKEMON_HEALED',
  'POKEMON_KO', 'POKEMON_PLAYED', 'POKEMON_SWITCHED', 'PRIZES_SET', 'PRIZE_AVAILABLE', 'PRIZE_TAKEN', 'RETREAT',
  'STATE_SYNC', 'STATUS_APPLIED', 'STATUS_BLOCKED', 'STATUS_REMOVED', 'SUDDEN_DEATH_START', 'SWITCH_REQUESTED',
  'TRAINER_PLAYED', 'TURN_START', 'TURN_TIMEOUT',
];

const payload = (playerId: number) => ({
  playerId, firstPlayerId: playerId, winnerId: playerId, turnNumber: 2, count: 2, pokemonName: 'Pikachu',
  trainerType: 'ITEM', abilityName: 'Carga', attackName: 'Trueno', condition: 'BURNED', result: 'HEADS',
  took: true, cardIds: ['secreta-1'], cardId: 'secreta-2', cardName: 'Carta Secreta', attaches: [{}],
});

describe('registro de la partida: eventos del servidor', () => {
  const events = signal<GameEvent[]>([]);

  function log(types: string[], playerId = 2): string[] {
    const fixture = TestBed.createComponent(BattleLogToggleComponent);
    fixture.componentRef.setInput('myUserId', 1);
    events.set(types.map((eventType) =>
      ({ eventType, gameId: 1, timestamp: '2026-06-14T12:00:00.000', payload: payload(playerId) })));
    fixture.detectChanges();
    const messages = fixture.componentInstance.entries().map((entry) => entry.message);
    fixture.destroy();
    return messages;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideTranslateService(),
        { provide: EventSequencerService, useValue: { sequencedEvents: events } },
      ],
    });
    TestBed.inject(TranslateService).setTranslation('es', es);
    TestBed.inject(TranslateService).setTranslation('en', en);
  });

  for (const lang of ['es', 'en']) {
    for (const playerId of [1, 2]) {
      it(`cada evento tiene su frase o no se anota (${lang}, jugador ${playerId})`, () => {
        TestBed.inject(TranslateService).use(lang);
        for (const type of SERVER_EVENTS) {
          const messages = log([type], playerId);
          if (SILENT_EVENTS.has(type)) {
            expect(messages).withContext(type).toEqual([]);
            continue;
          }
          expect(messages.length).withContext(type).toBe(1);
          // Neither a key, nor an internal name, nor a hole, nor a hidden card.
          expect(messages[0]).withContext(type).not.toMatch(/GAME\.|[A-Z]+_[A-Z]|\{\{|secreta/i);
          expect(messages[0]).withContext(type).not.toContain(
            type.split('_').map((w) => w[0] + w.slice(1).toLowerCase()).join(' ') + (type.includes('_') ? '' : '\0'));
        }
      });
    }
  }

  it('no anota un evento que no conoce', () => {
    expect(log(['ALGO_NUEVO_DEL_SERVIDOR'])).toEqual([]);
  });

  it('dice una sola vez que hay que reemplazar al Activo', () => {
    TestBed.inject(TranslateService).use('es');
    expect(log(['ACTIVE_REPLACEMENT_REQUIRED', 'ACTIVE_REPLACEMENT_REQUIRED'], 1))
      .toEqual(['Tenés que elegir un nuevo Pokémon Activo.']);
  });
});
