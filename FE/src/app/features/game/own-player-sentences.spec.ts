import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import en from '../../../../public/i18n/en.json';
import es from '../../../../public/i18n/es.json';
import { BattleLogToggleComponent } from './components/battle-log-toggle/battle-log-toggle.component';
import { TrainerPlayBannerComponent } from './components/trainer-play-banner/trainer-play-banner.component';
import { GameBoardComponent } from './game-board/game-board.component';
import { WebSocketService } from './game-board/websocket.service';
import { NotificationCenterComponent } from './notification-center/notification-center.component';
import { EventSequencerService } from './services/event-sequencer.service';

const ME = 1;
const RIVAL = 2;
const payload = {
  turnNumber: 3, count: 2, mulliganCount: 1, pokemonName: 'Pikachu', trainerType: 'ITEM', abilityName: 'Carga',
};

/** [event, who it is about, my sentence, the rival's sentence] in Spanish and English. */
type Case = [string, string, [string, string], [string, string]];

const LOG: Case[] = [
  ['GAME_START', 'firstPlayerId',
    ['Comenzó la partida. Jugás primero.', 'Comenzó la partida. Rival juega primero.'],
    ['The match started. You go first.', 'The match started. Opponent goes first.']],
  ['TURN_START', 'playerId',
    ['Turno 3: jugás vos.', 'Turno 3: juega Rival.'],
    ['Turn 3: you play.', 'Turn 3: Opponent plays.']],
  ['CARD_DRAWN', 'playerId',
    ['Robaste una carta.', 'Rival robó una carta.'],
    ['You drew a card.', 'Opponent drew a card.']],
  ['CARDS_DRAWN', 'playerId',
    ['Robaste 2 cartas.', 'Rival robó 2 cartas.'],
    ['You drew 2 cards.', 'Opponent drew 2 cards.']],
  ['MULLIGAN', 'playerId',
    ['Hiciste mulligan (1).', 'Rival hizo mulligan (1).'],
    ['You took a mulligan (1).', 'Opponent took a mulligan (1).']],
  ['POKEMON_PLAYED', 'playerId',
    ['Jugaste a Pikachu.', 'Rival jugó a Pikachu.'],
    ['You played Pikachu.', 'Opponent played Pikachu.']],
  ['POKEMON_EVOLVED', 'playerId',
    ['Evolucionaste a Pikachu.', 'Rival evolucionó a Pikachu.'],
    ['You evolved into Pikachu.', 'Opponent evolved into Pikachu.']],
  ['ENERGY_ATTACHED', 'playerId',
    ['Asignaste una Energía.', 'Rival asignó una Energía.'],
    ['You attached an Energy.', 'Opponent attached an Energy.']],
  ['TRAINER_PLAYED', 'playerId',
    ['Jugaste una carta de Objeto.', 'Rival jugó una carta de Objeto.'],
    ['You played an Item card.', 'Opponent played an Item card.']],
  ['ABILITY_USED', 'playerId',
    ['Usaste la habilidad Carga.', 'Rival usó la habilidad Carga.'],
    ['You used the Carga ability.', 'Opponent used the Carga ability.']],
  ['RETREAT', 'playerId',
    ['Retiraste a tu Pokémon Activo.', 'Rival retiró a su Pokémon Activo.'],
    ['You retreated your Active Pokémon.', 'Opponent retreated their Active Pokémon.']],
  ['ACTIVE_REPLACED', 'playerId',
    ['Cambiaste tu Pokémon Activo.', 'Rival cambió su Pokémon Activo.'],
    ['You changed your Active Pokémon.', 'Opponent changed their Active Pokémon.']],
  ['POKEMON_SWITCHED', 'playerId',
    ['Cambiaste tu Pokémon Activo.', 'Rival cambió su Pokémon Activo.'],
    ['You changed your Active Pokémon.', 'Opponent changed their Active Pokémon.']],
  ['PRIZE_AVAILABLE', 'playerId',
    ['Podés tomar una carta de Premio.', 'Rival puede tomar una carta de Premio.'],
    ['You may take a Prize card.', 'Opponent may take a Prize card.']],
  ['PRIZE_TAKEN', 'playerId',
    ['Tomaste una carta de Premio.', 'Rival tomó una carta de Premio.'],
    ['You took a Prize card.', 'Opponent took a Prize card.']],
  ['ENERGY_MOVED', 'playerId',
    ['Moviste una Energía.', 'Rival movió una Energía.'],
    ['You moved an Energy.', 'Opponent moved an Energy.']],
  ['PLAYER_DISCONNECTED', 'playerId',
    ['Te desconectaste.', 'Rival se desconectó.'],
    ['You disconnected.', 'Opponent disconnected.']],
  ['PLAYER_RECONNECTED', 'playerId',
    ['Te reconectaste.', 'Rival se reconectó.'],
    ['You reconnected.', 'Opponent reconnected.']],
  ['TURN_TIMEOUT', 'playerId',
    ['Se agotó el tiempo de tu turno.', 'Se agotó el tiempo del turno de Rival.'],
    ['You ran out of turn time.', 'Opponent ran out of turn time.']],
  ['TURN_DEADLINE_EXPIRED', 'playerId',
    ['Tu turno terminó por tiempo.', 'El turno de Rival terminó por tiempo.'],
    ['Your turn ended on time.', "Opponent's turn ended on time."]],
  ['GAME_OVER', 'winnerId',
    ['Terminó la partida. Ganaste.', 'Terminó la partida. Ganó Rival.'],
    ['The match ended. You won.', 'The match ended. Opponent won.']],
];

const NOTICES: Case[] = [
  ['POKEMON_PLAYED', 'playerId',
    ['Jugaste un Pokémon a la Banca.', 'Misty jugó un Pokémon a la Banca.'],
    ['You played a Pokémon to the Bench.', 'Misty played a Pokémon to the Bench.']],
  ['ENERGY_ATTACHED', 'playerId',
    ['Asignaste una carta de Energía.', 'Misty asignó una carta de Energía.'],
    ['You attached an Energy card.', 'Misty attached an Energy card.']],
  ['TRAINER_PLAYED', 'playerId',
    ['Jugaste una carta de Objeto.', 'Misty jugó una carta de Objeto.'],
    ['You played an Item card.', 'Misty played an Item card.']],
  ['ABILITY_USED', 'playerId',
    ['Usaste Carga.', 'Misty usó Carga.'],
    ['You used Carga.', 'Misty used Carga.']],
  ['RETREAT', 'playerId',
    ['Retiraste a tu Pokémon Activo.', 'Misty retiró a su Pokémon Activo.'],
    ['You retreated your Active Pokémon.', 'Misty retreated their Active Pokémon.']],
  ['ACTIVE_REPLACED', 'playerId',
    ['Promoviste un nuevo Pokémon Activo.', 'Misty promovió un nuevo Pokémon Activo.'],
    ['You promoted a new Active Pokémon.', 'Misty promoted a new Active Pokémon.']],
];

type MessageFor = { messageFor(event: unknown): string };

describe('frases sobre el jugador propio y sobre el rival', () => {
  let translate: TranslateService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideTranslateService(), provideHttpClient(), provideHttpClientTesting(),
        { provide: WebSocketService, useValue: { state: signal(null) } },
        { provide: EventSequencerService, useValue: { sequencedEvents: signal([]), lastSequencedEvent: signal(null) } },
      ],
    });
    translate = TestBed.inject(TranslateService);
    translate.setTranslation('es', es);
    translate.setTranslation('en', en);
  });

  function check(component: unknown, cases: Case[]): void {
    (['es', 'en'] as const).forEach((lang, i) => {
      translate.use(lang);
      for (const [eventType, who, ...texts] of cases) {
        const say = (id: number) => (component as MessageFor).messageFor(
          { eventType, payload: { ...payload, [who]: id } });
        expect([say(ME), say(RIVAL)]).withContext(`${lang} ${eventType}`).toEqual(texts[i]);
      }
    });
  }

  it('en el registro de la partida', () => {
    const fixture = TestBed.createComponent(BattleLogToggleComponent);
    fixture.componentRef.setInput('myUserId', ME);
    check(fixture.componentInstance, LOG);
  });

  it('en los avisos, aunque mi nombre de cuenta sea «Vos»', () => {
    const fixture = TestBed.createComponent(NotificationCenterComponent);
    fixture.componentRef.setInput('myUserId', ME);
    fixture.componentRef.setInput('myPlayerName', 'Vos');
    fixture.componentRef.setInput('opponentPlayerName', 'Misty');
    check(fixture.componentInstance, NOTICES);
  });

  it('nombra cada tipo de carta jugada, para los dos jugadores', () => {
    const log = TestBed.createComponent(BattleLogToggleComponent);
    log.componentRef.setInput('myUserId', ME);
    const notices = TestBed.createComponent(NotificationCenterComponent);
    notices.componentRef.setInput('myUserId', ME);
    notices.componentRef.setInput('opponentPlayerName', 'Misty');
    const say = (component: unknown, playerId: number, trainerType: string) =>
      (component as MessageFor).messageFor({ eventType: 'TRAINER_PLAYED', payload: { playerId, trainerType } });
    const types: [string, string, string][] = [
      ['ITEM', 'una carta de Objeto', 'an Item card'],
      ['SUPPORTER', 'un Partidario', 'a Supporter'],
      ['STADIUM', 'un Estadio', 'a Stadium'],
      ['TOOL', 'una Herramienta Pokémon', 'a Pokémon Tool'],
      ['ENERGY', 'una carta de Energía', 'an Energy card'],
      ['OTHER', 'una carta de Entrenador', 'a Trainer card'],
    ];
    for (const [type, spanish, english] of types) {
      translate.use('es');
      expect([say(log.componentInstance, ME, type), say(log.componentInstance, RIVAL, type)])
        .toEqual([`Jugaste ${spanish}.`, `Rival jugó ${spanish}.`]);
      expect([say(notices.componentInstance, ME, type), say(notices.componentInstance, RIVAL, type)])
        .toEqual([`Jugaste ${spanish}.`, `Misty jugó ${spanish}.`]);
      translate.use('en');
      expect([say(log.componentInstance, ME, type), say(notices.componentInstance, RIVAL, type)])
        .toEqual([`You played ${english}.`, `Misty played ${english}.`]);
    }
  });

  it('en la moneda que descarta una Energía dice de quién es', () => {
    const board = { myUserId: signal(ME) };
    const key = (actorPlayerId: number) => (GameBoardComponent.prototype as unknown as {
      attackFlipSubtitleKey(reason: string, result: string, results: undefined, p: object): string;
    }).attackFlipSubtitleKey.call(board, 'DISCARD_ENERGY_DEFENDER', 'HEADS', undefined, { actorPlayerId });
    for (const [lang, mine, theirs] of [
      ['es', '¡Cara! Se descarta una Energía de tu rival.', '¡Cara! Se descarta una Energía tuya.'],
      ['en', "Heads! One of your opponent's Energy cards is discarded.", 'Heads! One of your Energy cards is discarded.'],
    ]) {
      translate.use(lang);
      expect(translate.instant(key(ME))).toBe(mine);
      expect(translate.instant(key(RIVAL))).toBe(theirs);
    }
  });

  it('en la carta jugada', () => {
    for (const [lang, mine, theirs] of [['es', 'USASTE', 'USÓ'], ['en', 'USED', 'USED']]) {
      translate.use(lang);
      for (const [side, used] of [['me', mine], ['opponent', theirs]]) {
        const fixture = TestBed.createComponent(TrainerPlayBannerComponent);
        fixture.componentRef.setInput('cardId', '');
        fixture.componentRef.setInput('side', side);
        fixture.detectChanges();
        expect(fixture.nativeElement.querySelector('.tpb-used').textContent.trim()).toBe(used);
        fixture.destroy();
      }
    }
  });

  it('en la moneda que lastima al que ataca', () => {
    const board = { myUserId: signal(ME) };
    const key = (actorPlayerId: number) => (GameBoardComponent.prototype as unknown as {
      attackFlipSubtitleKey(reason: string, result: string, results: undefined, p: object): string;
    }).attackFlipSubtitleKey.call(board, 'FLIP_TAILS_SELF_DAMAGE', 'TAILS', undefined, { actorPlayerId });
    for (const [lang, mine, theirs] of [
      ['es', 'Cruz. Te hacés 20 de daño.', 'Cruz. Se hace 20 de daño a sí mismo.'],
      ['en', 'Tails. 20 damage to itself.', 'Tails. 20 damage to itself.'],
    ]) {
      translate.use(lang);
      expect(translate.instant(key(ME), { selfDamage: 20 })).toBe(mine);
      expect(translate.instant(key(RIVAL), { selfDamage: 20 })).toBe(theirs);
    }
  });
});
