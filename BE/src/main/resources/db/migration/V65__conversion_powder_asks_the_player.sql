-- "Choose either Asleep or Poisoned": the attacker chooses, so the card resolves it (Xy1ChoiceCards)
-- and no longer has fixed effects.
DELETE FROM attack_effects WHERE card_id = 'xy1-17' AND attack_name = 'Conversion Powder';
