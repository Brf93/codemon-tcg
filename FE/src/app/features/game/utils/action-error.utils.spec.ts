import { TestBed } from '@angular/core/testing';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import en from '../../../../../public/i18n/en.json';
import es from '../../../../../public/i18n/es.json';
import { actionErrorMessage } from './action-error.utils';

describe('actionErrorMessage', () => {
  let translate: TranslateService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideTranslateService()] });
    translate = TestBed.inject(TranslateService);
    translate.setTranslation('es', es);
    translate.setTranslation('en', en);
    translate.use('es');
  });

  const CASES: [string, string][] = [
    ['Already attached energy this turn', 'Ya asignaste una Energía en este turno.'],
    ['Active Pokemon is Paralyzed and cannot attack', 'Tu Pokémon está Paralizado: no puede atacar.'],
    ['Insufficient energy to retreat (cost=2)', 'Te falta Energía para retirarte (cuesta 2).'],
    ['Cannot evolve Pikachu with Charizard', 'Pikachu no evoluciona a Charizard.'],
    ['NO_EFFECT:Target Pokémon has no damage to heal', 'No hay daño para curar.'],
    ['Corner: this Pokemon cannot retreat this turn.', 'No se puede retirar en este turno (Corner).'],
    ['X Blast: this Pokemon cannot use X Blast this turn.', 'No puede usar ese ataque en este turno.'],
    ['Torment: this Pokemon cannot use the chosen attack this turn.', 'No puede usar ese ataque en este turno.'],
    ['Must pick a card from your deck first', 'Primero hay que terminar la elección pendiente.'],
    ['Must choose a replacement Pokemon first', 'Primero hay que elegir el nuevo Pokémon Activo.'],
    ['Action not supported in DRAW_PHASE: RETREAT', 'Eso no se puede hacer en este momento.'],
  ];
  for (const [reason, text] of CASES) {
    it(`puts "${reason}" in Spanish`, () => expect(actionErrorMessage(translate, reason)).toBe(text));
  }

  it('follows the chosen language', () => {
    translate.use('en');
    expect(actionErrorMessage(translate, 'Already attached energy this turn')).toBe('You already attached an Energy this turn.');
  });

  it('never shows an internal sentence it does not know', () => {
    for (const reason of ['Card not found in lookup: xy1-1', '', null, undefined]) {
      expect(actionErrorMessage(translate, reason)).toBe('No se pudo completar la acción');
    }
  });
});
