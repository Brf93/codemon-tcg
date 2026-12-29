import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import { ActionType, GameStateDTO } from './game.models';
import { GameBoardComponent } from './game-board.component';
import { GameService } from './game.service';
import { OptimisticGameStore } from '../services/optimistic-game-store.service';

interface Interno {
  _setupCeremonyActive: { set(v: boolean): void };
  handleGameEvent(evento: unknown, contexto: unknown): Promise<void>;
}

describe('GameBoardComponent: manos sin Pokémon Básicos', () => {
  let tablero: GameBoardComponent;
  let enviar: jasmine.Spy;

  function llega(setupSubPhase: string, mulliganCounts: Record<number, number> = {}) {
    TestBed.inject(OptimisticGameStore).setServerState({
      currentStateName: 'SETUP', setupSubPhase, mulliganCounts, turnNumber: 0, matchType: 'ROOM',
      setupConfirmedPlayerIds: [], pendingMulliganReveals: [], player1: lado(1), player2: lado(2),
    } as unknown as GameStateDTO);
    TestBed.tick();
  }

  const lado = (userId: number) => ({ userId, hand: [], bench: [], active: null, prizes: [], discard: [] });

  const enviados = (tipo: ActionType) => enviar.calls.allArgs().filter(([, accion]) => accion.type === tipo).length;

  beforeEach(() => {
    enviar = jasmine.createSpy('processAction').and.returnValue(of({}));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]), provideTranslateService(),
        { provide: GameService, useValue: { processAction: enviar } },
      ],
    });
    tablero = TestBed.runInInjectionContext(() => new GameBoardComponent());
    (tablero as unknown as Interno)._setupCeremonyActive.set(false);
  });

  it('avisa que está lista en cada reparto, aunque no vea el paso intermedio', () => {
    llega('AWAITING_CLIENT_READY');
    llega('AWAITING_CLIENT_READY', { 1: 1 });
    llega('AWAITING_CLIENT_READY', { 1: 2 });
    expect(enviados(ActionType.CLIENT_READY)).toBe(3);
  });

  it('avisa una sola vez por reparto', () => {
    llega('AWAITING_CLIENT_READY', { 1: 1 });
    llega('AWAITING_CLIENT_READY', { 1: 1 });
    expect(enviados(ActionType.CLIENT_READY)).toBe(1);
  });

  it('no avisa cuando el servidor no está esperando', () => {
    llega('PLACEMENT', { 1: 1 });
    expect(enviados(ActionType.CLIENT_READY)).toBe(0);
  });

  it('confirma cada mano revelada una sola vez', () => {
    tablero.onMulliganRevealContinue('mano-a');
    tablero.onMulliganRevealContinue('mano-a');
    tablero.onMulliganRevealContinue('mano-b');
    expect(enviados(ActionType.MULLIGAN_ACK)).toBe(2);
  });

  it('resalta los Básicos recién cuando se pueden colocar', () => {
    llega('AWAITING_CLIENT_READY', { 1: 1 });
    expect(tablero.handHighlightMode()).toBe('NONE');
    llega('PLACEMENT', { 1: 1 });
    expect(tablero.handHighlightMode()).toBe('BASIC_POKEMON');
  });

  function revelan(playerId: number, mulliganCount: number) {
    return (tablero as unknown as Interno).handleGameEvent({
      eventType: 'MULLIGAN_REVEAL',
      payload: { playerId, mulliganCount, revealId: 'r' + mulliganCount, handCards: [], deadlineEpochMs: Date.now() + 30_000 },
    }, {});
  }

  it('cierra el aviso de espera apenas se reparte la mano nueva', async () => {
    tablero.myUserId.set(1);
    llega('AWAITING_CLIENT_READY', { 1: 1 });
    const terminado = revelan(1, 2);
    TestBed.tick();
    expect(tablero.mulliganWaitingData()).not.toBeNull();
    llega('MULLIGAN_REVEAL_PENDING', { 1: 1 });
    expect(tablero.mulliganWaitingData()).not.toBeNull();
    llega('PLACEMENT', { 1: 2 });
    expect(tablero.mulliganWaitingData()).toBeNull();
    await expectAsync(terminado).toBeResolved();
  });

  it('muestra la mano del rival hasta que se reparte la nueva', () => {
    tablero.myUserId.set(1);
    llega('AWAITING_CLIENT_READY');
    void revelan(2, 1);
    TestBed.tick();
    expect(tablero.mulliganRevealData()).not.toBeNull();
    llega('AWAITING_CLIENT_READY', { 2: 1 });
    expect(tablero.mulliganRevealData()).toBeNull();
  });
});
