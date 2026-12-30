import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { OptimisticGameStore } from '../services/optimistic-game-store.service';
import { GameBoardComponent } from './game-board.component';
import { GameStateDTO } from './game.models';

describe('GameBoardComponent: cuenta regresiva del turno', () => {
  const START = new Date('2026-05-01T12:00:00Z').getTime();
  let board: GameBoardComponent;

  const at = (seconds: number) => new Date(START + seconds * 1000).toISOString();

  /** A state sync whose clock started `startedAt` seconds after the first one. */
  function sync(startedAt: number, extra: Partial<GameStateDTO> = {}): void {
    TestBed.inject(OptimisticGameStore).setServerState({
      currentStateName: 'MAIN_PHASE', currentTurnPlayerId: 1, turnNumber: 3, setupConfirmedPlayerIds: [],
      turnStartedAt: at(startedAt), turnActionDeadlineAt: at(startedAt + 90), turnActionLimitSeconds: 90,
      player1: { userId: 1, hand: [], bench: [] }, player2: { userId: 2, hand: [], bench: [] }, ...extra,
    } as unknown as GameStateDTO);
    TestBed.tick();
  }

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(START));
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), provideTranslateService()],
    });
    board = TestBed.runInInjectionContext(() => new GameBoardComponent());
  });

  afterEach(() => {
    board.ngOnDestroy();
    jasmine.clock().uninstall();
  });

  it('no salta con otra sincronización del mismo reloj', () => {
    sync(0);
    jasmine.clock().tick(30_000);
    sync(0, { energyAttachedThisTurn: true });
    expect(board.turnSecondsLeft()).toBe(60);
  });

  it('vuelve a empezar cuando el servidor le da el turno de decidir a otro, en el mismo turno', () => {
    sync(0);
    jasmine.clock().tick(50_000);
    sync(50, { awaitingChoicePlayerId: 2 });
    expect(board.turnSecondsLeft()).toBe(90);
    jasmine.clock().tick(20_000);
    sync(70, { awaitingChoicePlayerId: null });
    expect(board.turnSecondsLeft()).toBe(90);
  });

  it('muestra lo que queda según el servidor si el cambio llega tarde', () => {
    sync(0);
    jasmine.clock().tick(60_000);
    sync(40);
    expect(board.turnSecondsLeft()).toBe(70);
  });

  it('nunca muestra más que un turno entero si el reloj del equipo atrasa', () => {
    sync(600);
    expect(board.turnSecondsLeft()).toBe(90);
  });
});
