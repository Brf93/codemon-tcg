import { signal } from '@angular/core';
import { DamageBreakdown } from '../components/damage-breakdown-overlay/damage-breakdown-overlay.component';
import { GameBoardComponent } from './game-board.component';

type Handler = (this: unknown, event: unknown, context: unknown) => void;

describe('GameBoardComponent: relato del combate', () => {
  const handle = (GameBoardComponent.prototype as unknown as { handleGameEvent: Handler }).handleGameEvent;

  function sincronizar(phase: DamageBreakdown['phase']) {
    const board = {
      damageBreakdown: signal({ phase } as DamageBreakdown | null),
      wsService: { applyStateSync: jasmine.createSpy('applyStateSync') },
    };
    handle.call(board, { eventType: 'STATE_SYNC', payload: {} }, {});
    expect(board.wsService.applyStateSync).toHaveBeenCalled();
    return board.damageBreakdown();
  }

  it('cierra el anuncio de un ataque que no hizo daño', () => {
    expect(sincronizar('announcement')).toBeNull();
  });

  it('no corta el cálculo de daño que se está mostrando', () => {
    expect(sincronizar('calculation')).not.toBeNull();
  });
});
