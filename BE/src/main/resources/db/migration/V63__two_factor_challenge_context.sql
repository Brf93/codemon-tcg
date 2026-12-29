-- El desafio del segundo factor queda atado a la IP que paso la contrasena.
ALTER TABLE two_factor_challenges ADD COLUMN client_ip VARCHAR(45);
