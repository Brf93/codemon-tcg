-- Las cuentas sembradas por V31 (master) y V55 (e2e_tester) quedan sin poder ingresar
-- mientras conserven la contraseña publicada. Si alguien la cambió, no se tocan.
-- No se borra nada. La demo local y el perfil e2e las vuelven a habilitar al arrancar
-- (ver SeedAccountsRunner).

UPDATE refresh_tokens
   SET revoked_at = CURRENT_TIMESTAMP, revocation_reason = 'ACCOUNT_DISABLED'
 WHERE revoked_at IS NULL
   AND user_id IN (SELECT id FROM users WHERE password_hash =
       '$2y$10$hsxbkPHufi7kX0C.nVr1le2OflOzNWPjM5fYpnMWQ..Ogpbm3NLqe');

-- Se vencen con margen: la aplicación compara con su hora local y la base puede estar en UTC.
UPDATE trusted_ips
   SET expires_at = CURRENT_TIMESTAMP - INTERVAL '2' DAY
 WHERE user_id IN (SELECT id FROM users WHERE password_hash =
       '$2y$10$hsxbkPHufi7kX0C.nVr1le2OflOzNWPjM5fYpnMWQ..Ogpbm3NLqe');

UPDATE two_factor_challenges
   SET expires_at = CURRENT_TIMESTAMP - INTERVAL '2' DAY
 WHERE user_id IN (SELECT id FROM users WHERE password_hash =
       '$2y$10$hsxbkPHufi7kX0C.nVr1le2OflOzNWPjM5fYpnMWQ..Ogpbm3NLqe');

-- V31 y V55 guardan el mismo hash: las cuentas se distinguen por el correo.
-- El marcador no es un hash BCrypt, así que ninguna contraseña coincide.
UPDATE users
   SET password_hash = '!disabled:e2e', updated_at = CURRENT_TIMESTAMP
 WHERE email = 'e2e@codemon.local'
   AND password_hash = '$2y$10$hsxbkPHufi7kX0C.nVr1le2OflOzNWPjM5fYpnMWQ..Ogpbm3NLqe';

UPDATE users
   SET password_hash = '!disabled:master', updated_at = CURRENT_TIMESTAMP
 WHERE password_hash = '$2y$10$hsxbkPHufi7kX0C.nVr1le2OflOzNWPjM5fYpnMWQ..Ogpbm3NLqe';
