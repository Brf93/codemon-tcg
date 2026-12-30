-- The effects of these attacks are derived from the card text by AttackEffectParser. Removing the
-- rows makes AttackEffectSeedRunner derive them again on startup, now as the card says.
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
    ('xy1-105', 'Fake Out'),
    ('xy1-19', 'Charge Dash'),
    ('xy1-46', 'Energy Glide'),
    ('xy1-46', 'Electron Crush'),
    ('xy1-143', 'Energy Glide'),
    ('xy1-143', 'Electron Crush'),
    ('xy1-57', 'Eerie Voice'),
    ('xy1-57', 'Spirit Scream'),
    ('xy1-59', 'Earthquake'),
    ('xy1-61', 'Mad Mountain'),
    ('xy1-74', 'Confusion Wave'),
    ('xy1-80', 'Tailspin Piledriver'),
    ('xy1-145', 'Tailspin Piledriver'),
    ('xy1-87', 'Heartfelt Song'),
    ('xy1-99', 'Rage'),
    ('xy1-100', 'Seething Anger'),
    ('xy1-101', 'Second Bite'),
    ('xy1-107', 'Hypno Headbutt')
);
