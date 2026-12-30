-- The effects of these attacks are derived from the card text by AttackEffectParser. Removing the
-- rows makes AttackEffectSeedRunner derive them again on startup, now with the coin each one needs.
DELETE FROM attack_effects
WHERE (card_id, attack_name) IN (
    ('xy1-16', 'Stun Spore'),
    ('xy1-32', 'Clamp Crush'),
    ('xy1-40', 'Lick'),
    ('xy1-42', 'Nuzzle'),
    ('xy1-67', 'Dynamic Punch'),
    ('xy1-73', 'Night Claw'),
    ('xy1-76', 'Distortion Beam'),
    ('xy1-88', 'Body Slam'),
    ('xy1-101', 'Glare'),
    ('xy1-105', 'Fake Out')
);
