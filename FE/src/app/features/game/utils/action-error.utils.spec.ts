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
    ['NO_EFFECT:Water Shuriken: there is no Water Energy in your hand.', 'No tenés Energía Agua en la mano.'],
    ['Upside-Down Evolution: this Pokemon is not Confused.', 'Ese Pokémon no está Confundido.'],
    ['Upside-Down Evolution: this Pokemon cannot evolve this turn.', 'Ese Pokémon no puede evolucionar en este turno.'],
    ['You cannot evolve on your first turn', 'No podés evolucionar en tu primer turno.'],
    ['Upside-Down Evolution: you cannot evolve on your first turn.', 'No podés evolucionar en tu primer turno.'],
    ['Fairy Transfer: there is no Fairy Energy to move.', 'No hay Energía Hada para mover.'],
    ['Drive Off: the opponent has no Benched Pokemon.', 'Tu rival no tiene Pokémon en la Banca.'],
    ['Invalid selection for Mine', 'Esa elección no es válida.'],
    ['Must choose what the card asks first', 'Primero hay que terminar la elección pendiente.'],
    ['It is not your turn', 'No es tu turno.'],
    ['Not your turn', 'No es tu turno.'],
    ['Waiting for a choice from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for bench targets from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for energy-attach targets from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for an Energy move from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for switch target from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for deck search from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for replacement from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for prize from player 7', 'Esperá: tu rival tiene que elegir primero.'],
    ['Waiting for coin flip winner to choose who goes first', 'Esperá: tu rival tiene que elegir primero.'],
    ['Stance Change: the other Aegislash form is not in your hand.', 'No tenés la otra forma de Aegislash en la mano.'],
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
